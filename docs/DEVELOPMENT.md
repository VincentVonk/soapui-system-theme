# Development and technical notes

Technical documentation for SoapUI System Theme **0.3.4**.
For installation and everyday use, start with the [README](../README.md).
For distribution, use the [manual release guide](RELEASING.md).

## Development prerequisites

- Windows with an interactive desktop session.
- SoapUI Open Source **5.10.0 or 5.10.1**, including its `bin/`, `lib/` and bundled Java runtime.
- A **JDK 17 or newer** with `javac.exe`, `jar.exe` and `java.exe`. A JRE alone cannot compile the plugin.
- PowerShell to run the repository's build and test scripts.

The build uses installed SoapUI libraries; Maven and dependency downloads are not required.
Java is compiled with `--release 17` for SoapUI's Java 17 runtime.
Both SoapUI 5.10.0 and 5.10.1 have passed the regression suite. The plugin metadata specifies a minimum of 5.10.0.
ReadyAPI is not separately supported.

## Building from source

Run from the source checkout:

```powershell
.\build.ps1
```

If automatic detection fails, specify the installation directories:

```powershell
.\build.ps1 -SoapUiHome 'C:\Program Files\SmartBear\SoapUI-5.10.0' -JdkHome 'C:\Program Files\Java\jdk-27.0.1.0.2'
```

Use paths that exist on your machine. `SoapUiHome` is the directory containing `bin` and `lib`.
An upgraded installation can retain an older directory name. The build and desktop tests identify the version from `bin\soapui-5.10.0.jar` or `bin\soapui-5.10.1.jar`. Auto-detection prefers 5.10.1 when both versions are installed. Use `-SoapUiHome` to select a specific installation.
It tries `JAVA_HOME` and the supported Program Files locations for a JDK when `-JdkHome` is omitted.

The output is `dist\soapui-system-theme-0.3.4.jar`.
The build clears compiled classes, test classes and copied resources before compiling, so obsolete files cannot enter a later JAR.
It includes `LICENSE`, `THIRD_PARTY_NOTICES.md` and `licenses/` under `META-INF/`, without embedding host libraries.

`build.ps1` runs the full test suite by default. Its `-SkipTests` switch is for a compilation-only development build;
it does not establish release readiness. `release.ps1` has no equivalent skip option.

## Testing and validation

Run `build.ps1` without `-SkipTests` to compile, package and execute:

- Component, editor and repeated Light/Dark restoration checks.
- Legacy toolbar, icon, table, tree and scrollbar checks.
- `ThemeStateRegressionTests` for component-owned snapshots, live host changes, fallback renderers, selections and reparenting.
- Failure injection for rollback, retry and shutdown with incomplete restoration.
- Internal-window control rendering and minimize/maximize/restore/close action checks.
- Dialog headers, About content, help icons, read-only error text and the tab-layout glyph.
- Real bundled JavaFX Endpoint Explorer and offline start-page rendering.
- Asynchronous controller switching, unreadable OS preferences, manual overrides and saved settings.
- Windows 11 native-title-bar read-back, restoration, dialog and helper-lifecycle checks where supported.
- Discovery and initialization through SoapUI's actual plugin loader, with plugin classes absent from the test application classpath.
- The actual SoapUI desktop with the packaged JAR, a synthetic project and dialogs.

The build prefers SoapUI's bundled JRE for the Java checks. `test-ui.ps1`, which the full build calls,
launches the actual desktop with that bundled runtime and expects `jre\bin\java.exe`.
The desktop scenario can also be repeated after a complete build:

```powershell
.\test-ui.ps1 -SoapUiHome 'C:\Program Files\SmartBear\SoapUI-5.10.0'
```

Component tests use `build/test-home`. Each desktop run creates a fresh `build/ui-home-<guid>` profile.
Before launch, `scripts/UiTestProfile.ps1` requires exactly one JAR in the new plugin directory and checks its name,
entry point, embedded version and SHA-256 against the build. Previous profiles are left alone.
The loader and desktop tests both read the actual SoapUI version at runtime and compare it with the requested host.
The full desktop test uses a test-only in-memory Java Preferences factory, avoiding user-registry preference writes.
It creates synthetic local content and does not send API requests or execute user test scripts.
Most rendering is offscreen. Windows 11 native-title-bar checks briefly show test windows without requesting keyboard focus
and capture compositor output, because Swing's `printAll` cannot verify DWM's native title bar. The desktop capture checks the SoapUI native icon and expected menu surface before accepting title-bar pixels; the interactive test window must be unobscured.
SoapUI's legacy JGoodies library still requires a desktop session, even for offscreen rendering.

The web test starts with page scripts disabled and executes only the bundled UI scripts needed by the fixtures,
skipping Google Analytics. Its HTTP/2-loader workaround is test-only; the plugin changes no network setting.
See the [test report](../TEST-REPORT.md) for the original environment, exact checks, screenshots inspected and caveats.
Its dated entries are historical evidence, not a claim that those checks ran during every documentation update.
The 25 October hover-fix run records 500 explicit checks plus the controller/loader/desktop scenarios; the earlier 358/378 totals cover earlier scopes.

A useful manual acceptance check is to keep unsaved request text and a selection, let the existing Windows scheduler change
the app theme, and open another request. Return to Light and check appearance, text and selection. Allow approximately 3–5 seconds after an OS change.

### Optional table retention diagnostic

After a full build, run the following from the repository root in the same Windows desktop session.
Use the same SoapUI installation as the build. Supply `-SoapUiHome` to the resolver to override detection.

```powershell
. .\scripts\SoapUiInstallation.ps1
$hostInfo = Resolve-SoapUiInstallation
$java = Join-Path $hostInfo.Home 'jre\bin\java.exe'
$cp = "build\test-classes;build\classes;build\resources;$($hostInfo.Jar);$($hostInfo.Home)\lib\*"
& $java "-Duser.home=$PWD\build\test-home" "-Djava.io.tmpdir=$PWD\build\tmp" -cp $cp soapui.systemtheme.TableRetentionDiagnostic
```

For each variant, the EDT creates 40 control and 40 patched 2×2 tables under the same dark look and feel.
The diagnostic drains the EDT and samples weak references for up to 2.5 seconds per phase, first in Dark and then in Light.
The four variants cover plain Swing, a renderer holding its table, a shared renderer and SoapUI's `JTableFactory`.
Remaining controls make the measurement inconclusive. Repeat a suspicious result and inspect reference paths.
Garbage collection timing does not determine the build exit code. The regular suite checks snapshot lifecycle deterministically.

## Source layout and plugin identity

| Location | Purpose |
| --- | --- |
| `src/main/java/soapui/systemtheme/` | Plugin entry point, controller, Swing/JavaFX styling and Windows integration. |
| `src/main/resources/soapui/systemtheme/` | Original embedded Windows title-bar helper. |
| `src/test/java/soapui/systemtheme/` | Regression and integration fixtures. |
| `src/test/java/com/eviware/soapui/plugins/` | Original test code exercising SoapUI's package-private loader API; excluded from the plugin JAR. |
| `tests/release.Tests.ps1` | Isolated packaging/installer checks using a synthetic build. |
| `build/` | Generated classes, resources, profiles, logs and test screenshots; ignored by Git. |
| `dist/` | Locally built, versioned plugin JAR; ignored by Git. |
| `releases/` | Generated binary ZIP; ignored by Git. |

The Java namespace is `soapui.systemtheme`. The published plugin group ID remains `nl.vincentvonk.soapui`, with the name `System Theme`,
so the namespace cleanup does not change the identity recognized by SoapUI.
The minimum SoapUI version is metadata, rather than proof of compatibility with every later version.

## Version source and binary metadata

`SystemThemePlugin.VERSION` is the central compile-time version constant. The plugin annotation, startup/About text, build and desktop-test scripts use that source. The build embeds the same value in `META-INF/soapui-system-theme.version`; loader and release checks compare the binary value with the source version.

The standalone installer/uninstaller obtain the packaged version from the unique project-version reference in `THIRD_PARTY_NOTICES.md`, which already belongs to the binary ZIP. They do not need Java sources or an additional helper file. Release preparation checks that notices, documentation and scripts agree with the source constant and preserves the existing ZIP layout. Documentation references still require an intentional update for a future version; they are checked rather than silently rewritten.

## Theme detection and switching

`ThemeController` adds the Theme menu, loads the saved mode and polls the Windows preference on a background worker.
Swing changes run on the event-dispatch thread. The plugin avoids UI initialization in headless use such as command-line runners.

`WindowsAppTheme` uses an absolute `reg.exe` path beneath `SystemRoot`, with a bounded query timeout. It reads, without modifying:

```text
HKCU\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize
AppsUseLightTheme
```

`0` means Dark; `1` means Light. The plugin follows the **application** theme, rather than only the taskbar color or system theme.
The polling interval is three seconds while **Follow Windows** is selected. Manual Light/Dark modes suspend OS queries. Returning to Follow Windows immediately schedules a fresh background reading and retains the current appearance until a valid result arrives. A generation token discards results from an earlier selection, including work already in flight when manual mode is chosen. Existing Windows schedulers, including Auto Dark Mode / Dark Mode X,
control the time of the OS transition; this plugin does not create schedules.
An unreadable preference retains the current appearance, logs a warning and is retried. Manual overrides remain available.

The mode is saved in `%USERPROFILE%\.soapuios\system-theme.properties` as `SYSTEM`, `LIGHT` or `DARK`.
It is read at the next startup; use the menu to change the active session immediately.
A short light appearance can precede the first Windows reading during startup.

## Swing styling and restoration

`ThemeEngine` applies the dark palette and records original colors, UI defaults, renderers and icons for restoration.
It styles standard panels, menus, fields, trees, tables and supported dialogs, and patches components opened while Dark is active.
Existing request/response and script documents and project models are not rebuilt to change their appearance.
The targeted editor/controller tests check document identity, text and editor-selection preservation; those checks do not establish coverage of every editor or third-party component.
Swing components hold private snapshots with a weak index for restoration. Detached live components retain their state.
Column listeners and renderer back-references cannot reach a table through a strong snapshot value in the index.
For components first seen in Dark, each UI resource resolves against its component-specific Light default.
Explicit colors are tracked separately. Repatching records host replacements, and restoration checks the last applied value.
The switch preserves current caret and selection positions when the document is unchanged.

Restoration attempts independent steps even when one fails. Component snapshots and global defaults are retained until the complete restore succeeds, allowing another Light request to retry. While restoration is incomplete, the controller does not patch newly opened components as Dark. A new Dark request first completes the pending restoration before capturing a new baseline. The controller requests native Light restoration even when Swing restoration reports an error.

Important adaptations include:

- SoapUI's main menu bar paints a fixed white background and is also retained internally by SoapUI for dynamic menu updates. `MenuBarTheme` wraps that same bar in a Swing `JLayer`, which is the painting origin for both complete and incremental/hover repaints. The bar and its menus, actions and accelerator bindings retain their identities; input still reaches the original controls. A temporary root-layout adapter delegates measurement and positions the layer using the original menu bounds. Light removes the layer and restores the original root layout and menu parent. A sibling paint overlay was insufficient because direct menu repaints could bypass it.
- Main, navigator, inspector/log and project-overview toolbars use temporary Swing `JLayer` painting guards, preserving the actual bars, controls, actions and layout. Light unwraps a bar only if the layer still owns it. A host move or replacement takes precedence.
- Neutral dark icon pixels receive more contrast without modifying the source image. Colored status indicators retain their colors where possible.
- Table and tree painting uses temporary wrappers. Light checks wrapper identity for each type, column and tree, preserving host changes and inherited table defaults. Shared renderer colors have a weak cache.
- RSyntaxTextArea XML/JSON/Groovy/SQL editors receive dark text, syntax colors, caret, selection, line numbers and related gutter styling.
- Internal-window minimize/maximize/restore/close glyphs use dark faces and light symbols, including after state transitions. Original buttons, listeners and actions remain in place.
- DescriptionPanel's gradient uses its foreground as a paint color. Dark mode makes the panel opaque with a solid background, then restores the original paint properties.
- The read-only About pane temporarily uses a separate dark display document without the white splash background, preserving version, copyright, build date and hyperlinks. Light restores the original document by identity.
- The standard help glyph and tab-layout glyph receive original dark replacements with preserved dimensions/actions; Light unwraps only the plugin’s current icons. Normal and disabled icons are tracked independently.
- Default HTML text in read-only error/details views honors the component foreground. The document and text are retained and the display property is restored in Light. Editable HTML is excluded; explicit HTML colors can remain.

These are presentation changes. The error-message readability adjustment does not repair the exception reported by a dialog.

## JavaFX web styling

`FxWebTheme` is optional and watches supported `JFXPanel` components when used.
It applies a separate dark **user stylesheet** to Endpoint Explorer and known online/local SoapUI start pages.
It does not reload the page, rewrite its HTML, change input values or replace JavaScript actions.
The JavaFX thread records the current host stylesheet immediately before applying plugin CSS.
Light or navigation outside the allowlist restores it only while the installed CSS is still active.
Discovery leaves excluded pages and bound stylesheet properties alone. Light removes location listeners asynchronously.

The actual bundled Endpoint Explorer and offline starter page have been rendered and checked.
The known online starter URL is allowed, but the live page could not be loaded in the recorded test environment;
its complete visual appearance is unverified. SmartBear changes to the URL or page can require styling updates.
Other pages, including OAuth login pages, are outside this support. Logos and images are not recolored.

## Native Windows title bars

On Windows 11 build **22000 or later**, `WindowsTitleBar` requests `DWMWA_USE_IMMERSIVE_DARK_MODE` through DWM.
The original flag is captured and restored, instead of forcing caption/text colors whose original values could not be read reliably in the checked environment.
Windows retains the native decorations, drag/resize behavior and minimize/maximize/restore/close controls.

The original embedded PowerShell helper:

- Uses the operating system's Windows PowerShell/.NET and `user32`/`dwmapi` APIs, without redistributing those components or downloading libraries.
- Runs asynchronously outside Swing's event thread, through an absolute executable path, without a PowerShell profile or execution-policy change.
- Communicates through a private stdin/stdout protocol and targets decorated AWT frames/dialogs belonging to the current Java PID.
- Runs while Dark is active; Light, application closure or normal pipe closure restores captured settings and exits the helper.
- Includes newly opened decorated Java dialogs and skips unsupported/disappearing windows without disabling the remaining native styling.

The first helper startup can take a few seconds. If the helper cannot start or is restricted by local policy,
the Swing theme can still work while native title bars retain their ordinary appearance.
An unsupported helper response disables further attempts for that session. A transient startup/protocol failure closes the failed helper and blocks automatic window-refresh retries; a subsequent theme selection/application allows one new attempt. Repeated failures log one warning until a successful exchange resets that warning state. Startup, exchanges and cleanup stay off Swing's event thread.
A forcibly terminated helper cannot be guaranteed to run its restoration block; the normal Light/EOF cleanup and actual helper lifecycle are tested, but arbitrary OS-level process termination is not.
Windows 10 follows the unsupported-build path and retains its ordinary native title bars.
The recorded native validation was on Windows 11 build 26100; Windows 10 was not separately checked visually.

## Technical limitations

SoapUI Open Source 5.10.0 and 5.10.1 have been validated. Other versions, dialogs outside the test suite, and third-party plugins need separate checks.
Native Windows dialogs, some legacy/custom-painted components, charts and other embedded web pages can retain their own colors.
Images are not recolored; colors with semantic meaning are preserved where possible.
Accent colors, high-contrast settings and other OS customizations can affect native appearance.
Startup/page loading can briefly show the ordinary light appearance.

The test report's earlier general statements about light native title bars and offscreen-only testing describe the pre-0.3.2 scope.
Its later Windows-11 and readability sections record the expanded 0.3.2 behavior and compositor checks.
Historical test screenshots are generated under `build/`; the two selected README screenshots are committed under `docs/screenshots/`.
Do not interpret historical environment restrictions or counts as new validation of the current source checkout.

## Contributing and issue reports

Build with tests enabled before proposing code changes. Keep source and notices in Git; distribute binaries through GitHub Releases.
Include SoapUI version, Java version, theme setting and the affected screen when [reporting an issue](https://github.com/VincentVonk/soapui-system-theme/issues).
Use synthetic content without credentials or real request data.
For an initial repository upload or clone, see [GitHub setup](GITHUB_SETUP.md).

## Technical references

- [Microsoft: DWM window attributes](https://learn.microsoft.com/en-us/windows/win32/api/dwmapi/ne-dwmapi-dwmwindowattribute)
- [SoapUI 5.10.0 plugin loader](https://github.com/SmartBear/soapui/blob/v5.10.0/soapui/src/main/java/com/eviware/soapui/plugins/PluginLoader.java)
- [SoapUI plugin interface](https://github.com/SmartBear/soapui/blob/v5.10.0/soapui/src/main/java/com/eviware/soapui/plugins/Plugin.java)
- [SoapUI default theme](https://github.com/SmartBear/soapui/blob/v5.10.0/soapui/src/main/java/com/eviware/soapui/StandaloneSoapUICore.java)
- [SoapUI interface and fixed backgrounds](https://github.com/SmartBear/soapui/blob/v5.10.0/soapui/src/main/java/com/eviware/soapui/SoapUI.java)
- [SoapUI dialog headings](https://github.com/SmartBear/soapui/blob/v5.10.0/soapui/src/main/java/com/eviware/soapui/support/DescriptionPanel.java)
- [JavaFX browser component](https://github.com/SmartBear/soapui/blob/v5.10.0/soapui/src/main/java/com/eviware/soapui/support/components/EnabledWebViewBasedBrowserComponent.java)

Original project code is MIT-licensed. Keep [LICENSE](../LICENSE), [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md)
and [licenses/](../licenses/) with source distributions. The project license does not replace the host libraries' own terms.
