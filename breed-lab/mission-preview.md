# Mission panel preview

From an isolated checkout with the pinned IDEA distribution available as a library source:

```sh
gradle --offline --console=plain -PbreedLabLocalIdePath="$BREED_IDEA_PATH" :breed-lab:runMissionPreview
```

The standalone Compose window uses the distribution's JBR. Add
`--args=--status-only` for the adaptive Refresh header comparison.

- **Owner or Observer / F7** changes only the simulated perspective.
- **Examples / F8** selects or cycles the 14 phases and four additional cases.
- **Conditions / F10** selects or cycles Normal, Loading, Retained busy, Empty,
  Long text, Missing/error, Stale data, Missing attribution, Repeated messages,
  Communication and Replay. Changing condition resets the Refresh recorder.
- **Theme / F9** switches light and dark. **Narrow / Wide** resizes the window.
- **F11** restores the starting selection, condition, recorder, theme, scroll and size.
- **Tab / Shift+Tab** moves focus. **Enter / Space** activates a focused button.
  Refresh records one local intent and becomes disabled. Communication and Replay hide Refresh.
  Communication and replay have no reply or approval controls.
- Close via the window manager and relaunch the same command for a fresh process.

## Linux preview automation

Inside an existing Xvfb session with a window manager, opt in explicitly:

```sh
gradle --offline --console=plain -PbreedLabLocalIdePath="$BREED_IDEA_PATH" :breed-lab:runMissionPreview --args="--xvfb"
```

Combine with `--status-only` if needed. The ordinary desktop command above uses the
original renderer selection. The opt-in launcher starts one child using the same
JBR and classpath and sets `SKIKO_RENDER_API=SOFTWARE_COMPAT` only for that child.
It requires Linux and a display. The caller supplies and isolates Xvfb.

Close the window through the window manager. In automation, check both window
disappearance and the Gradle result. The preview may stay open indefinitely.
The close request starts a five-second exit deadline. Missing confirmation,
a nonzero exit or a timeout fails the task. The supervisor reports the child PID
and terminates only its own child if necessary. Keep the console log on failure.
The external harness still owns startup timeouts and the X server lifecycle.
