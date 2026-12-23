# Mission panel preview

From an isolated checkout with the pinned IDEA distribution available as a library source:

```sh
gradle --offline --console=plain -PbreedLabLocalIdePath="$BREED_IDEA_PATH" :breed-lab:runMissionPreview
```

The standalone Compose window uses the distribution's JBR. Add
`--args=--status-only` for the adaptive Refresh header comparison.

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
