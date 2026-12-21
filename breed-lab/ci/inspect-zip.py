import hashlib
import io
import json
from pathlib import Path
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from zipfile import ZipFile

zip_path, ide, delivery = map(Path, sys.argv[1:])
product = json.loads((ide / "product-info.json").read_text())
assert product["productCode"] == "IC" and product["version"] == "2025.1.4"
assert product["buildNumber"] == "251.27812.12"
with ZipFile(zip_path) as archive:
    assert archive.testzip() is None
    jars = sorted(name for name in archive.namelist() if not name.endswith("/"))
    assert all(Path(name).parent == Path("breed-lab/lib") for name in jars)
    with ZipFile(io.BytesIO(archive.read(f"breed-lab/lib/{zip_path.stem}.jar"))) as plugin:
        descriptor = ET.fromstring(plugin.read("META-INF/plugin.xml"))
        assert "org/evoleq/breed/lab/host/BreedLabToolWindowFactory.class" in plugin.namelist()
    assert f"breed-lab/lib/core-{descriptor.findtext('version')}.jar" in jars

assert descriptor.findtext("id") == "org.evoleq.breed.lab"
# Gradle bundledModule entries supply compilation dependencies. The installed IDE
# uses this descriptor to grant the plugin access to the bundled classloaders.
modules = {module.attrib["name"] for module in descriptor.findall("dependencies/module")}
for module in (
    "intellij.libraries.compose.foundation.desktop",
    "intellij.platform.jewel.foundation",
    "intellij.platform.jewel.ui",
    "intellij.platform.jewel.ideLafBridge",
):
    assert module in modules, f"Missing runtime module dependency: {module}"
    assert (ide / "lib/modules" / f"{module}.jar").is_file(), f"Missing IDE module: {module}"
bounds = descriptor.find("idea-version").attrib
assert bounds["since-build"] == bounds["until-build"] == product["buildNumber"]
delivery.mkdir(parents=True, exist_ok=True)
shutil.copy2(zip_path, delivery)
digest = hashlib.sha256(zip_path.read_bytes()).hexdigest()
(delivery / "SHA256SUMS").write_text(f"{digest}  {zip_path.name}\n")
(delivery / "manifest.json").write_text(json.dumps({
    "commit": subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip(),
    "pluginVersion": descriptor.findtext("version"),
    "ideVersion": product["version"],
    "ideBuild": product["buildNumber"],
    "sha256": digest,
    "archiveFiles": jars,
    "ideModules": sorted(str(path.relative_to(ide)) for path in ide.rglob("*.jar")
                         if any(token in path.name.lower() for token in ("compose", "jewel", "skiko"))),
    "ideRuntime": subprocess.check_output([ide / "jbr/bin/java", "-version"],
                                          stderr=subprocess.STDOUT, text=True),
}, indent=2) + "\n")
