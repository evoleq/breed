"""Only for the isolated container trial. Fixed service, no secret in arguments or output."""
from datetime import datetime
from http.client import HTTPSConnection
import json
from pathlib import Path
import ssl
import sys
import time

token = Path("/run/token").read_text().strip()
trusted = ssl.create_default_context(cafile="/run/site.pem")


def ping(nonce, credential):
    connection = HTTPSConnection("site.test", 10443, timeout=9, context=trusted)
    try:
        connection.request("POST", "/v1/ping", nonce, {
            "Content-Type": "text/plain", "Authorization": "Bearer " + credential
        })
        response = connection.getresponse()
        if response.status == 502 and nonce == "starting":
            # The proxy can start before the JVM opens the listener.
            return 502
        assert response.getheader("Cache-Control") == "no-store"
        body = response.read(1024)
        if response.status == 200:
            result = json.loads(body)
            assert result["status"] == "ok" and result["via"] == "bridge"
            assert result["nonce"] == nonce
            assert result["observedAt"].endswith("Z")
            datetime.fromisoformat(result["observedAt"])
        else:
            assert not body
        return response.status
    finally:
        connection.close()


def await_status(nonce, expected):
    for _ in range(40):
        try:
            status = ping(nonce, token)
        except ConnectionRefusedError:
            if expected != 503:
                raise
        else:
            if status == expected:
                return
            assert (status == 503 and expected == 200) or (status == 502 and nonce == "starting"), status
        time.sleep(0.5)
    raise RuntimeError(f"Expected status {expected}")


mode = sys.argv[1]
if mode == "before":
    await_status("starting", 503)
    assert ping("probe-1", "invalid") == 401
    print("PASS offline and unauthorized")
elif mode == "live":
    assert ping("probe-1", "invalid") == 401
    await_status("probe-1", 200)
    await_status("probe-2", 200)
    print("PASS two authenticated pings across outbound reconnect")
elif mode == "after":
    # A connection closed by the peer may still occupy the slot until its next read.
    assert ping("probe-2", token) in (502, 503)
    assert ping("probe-2", token) == 503
    print("PASS no cached success after disconnect")
else:
    raise ValueError("Unknown test phase")
