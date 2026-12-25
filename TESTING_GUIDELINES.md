# Testing Guidelines

## Staying off the screen

Tests must never get in the way of the user. No test, unit test or in-game test, may open a window, put an icon in the Dock,
take the window focus, move or lock the mouse cursor, play audible sound or open anything in the browser.

- **Unit tests** run headless: the root `build.gradle` gives every `Test` task `java.awt.headless=true` and `apple.awt.UIElement=true`.
  Without headless mode, macOS puts the test JVM in the Dock as soon as a test loads AWT (fonts, images). Never remove these properties,
  and never start SDL, Swing or anything else that opens a window from a unit test.
- **In-game tests** only run in off-screen test clients, see below. Never launch a normal client (`runClient`) for testing.
- To check a new kind of test, watch `lsappinfo list` while it runs. No process of the test may show up there with `type="Foreground"`,
  which is what gets a Dock icon, and `lsappinfo front` must never switch to it.

## Unit tests

- `util/LanguageFilesTest` checks all language files against English (same keys, no empty texts, the same format arguments,
  `%%` for a single percent sign), and `customization/FeatureTextsTest` checks the names and descriptions of actions, requirements,
  listeners and world placeholders. Don't add tests for the translations of single features.
- `testing/TestPlaceholderCaching` sets the global placeholder caching for tests and restores it afterwards:
  `@ExtendWith(TestPlaceholderCaching.class)` for every test of a class, `off()`/`on()` in a try-with-resources block for parts of a test.
- JUnit runs the tests one after the other, so they need no `@ResourceLock` or `@Execution` annotations.

## Off-screen test clients

Test clients must never show their window on screen, take focus away from the user or touch the mouse cursor. FancyMenu has a dev-only
off-screen mode for that, so always launch test clients through `offscreen_client.sh`:

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 25) sh offscreen_client.sh fabric
JAVA_HOME=$(/usr/libexec/java_home -v 25) sh offscreen_client.sh neoforge
```

- The script runs the loader's client task (`runClient`, or `Client` for Forge) with the `FANCYMENU_TEST_OFFSCREEN=true` environment variable.
  Extra arguments get passed on to Gradle.
- By default the client uses the `run_client` game directory. To test with a separate, clean game instance, set `FANCYMENU_TEST_RUN_DIR`
  to a folder name in the project root, for example `FANCYMENU_TEST_RUN_DIR=run_client_test`. The script passes it to the loader build
  scripts as the `fancymenu_client_run_dir` Gradle property. Rinku keeps its Chromium libraries (~360 MB) in the game directory and
  rejects a symlinked `rinku-libraries` folder as unsafe, so clone it into the new folder before its first launch:
  `cp -cR run_client/rinku-libraries <new folder>/` (an APFS clone, which takes no extra space).
- It sets `use-cache=false` in `<game directory>/config/rinku/rinku.properties` for the run, so Rinku's Chromium uses CEF's default profile
  instead of the user's persistent Rinku profile, and it clears the crash mark a killed test run leaves in that profile.
  Chromium would otherwise open a visible "Restore pages?" window.
- Off-screen clients of all workspaces run one at a time, guarded by a lock in `$TMPDIR`. A Chromium starting while another one uses
  the same profile makes the running one open a visible "New Tab" window. The script compiles the loader before waiting for the lock.
- For (Neo)Forge, it also sets `earlyWindowControl = false` in `<game directory>/config/fml.toml` for the run.
  The early loading window opens before any mod code runs, so the FML config is the only way to keep it closed
  (or to switch it to a hidden one, see "Testing with an early loading window" below).
- It sets `soundCategory_master:0.0` in `<game directory>/options.txt` for the run, so test clients stay silent.
- All of these files get restored when the script exits.
- The game log contains `Off-screen test client mode is active!` when the mode works.
- **Important:** Test clients must never open anything in the browser of the user. Closing the "Welcome to FancyMenu!" window in any way
  (its button, its close button, or `PiPWindow#close()`) opens the FancyMenu docs there, so off-screen clients never open that window,
  and `WebUtils#openWebLink` only logs links in them. Never close the Welcome window from test code, never close all open PiP windows
  in bulk to get rid of it, and never open links some other way.

### How it works

- `util/window/OffscreenTestClient` reads the environment variable. The mode only works in a development environment.
- `MixinRenderSystem` makes SDL run the game as macOS background app, so it gets no Dock icon and can't get activated.
- `MixinGui` does not open the Welcome window, and `WebUtils#openWebLink` does not open links.
- Minecraft creates its window hidden and shows it in `Window#show()` once the game is set up. `MixinWindow` skips the `SDL_ShowWindow`
  call there, and keeps the window windowed, because SDL shows fullscreen windows.
- On NeoForge, `MixinEarlyWindowHandoff` (neoforge module) keeps the game window hidden too. NeoForge shows it earlier, in
  `EarlyWindowHandoff#completeWindowHandoff`, after the early loading window handed over to Minecraft (also when there is no early loading window).
  `Window#show()` still runs on NeoForge afterwards, so both hooks are needed.
- `MixinInputConstants` skips the game's mouse grab and release. SDL would move the real cursor even for the hidden window,
  for example when a test enters or leaves a world.
- `MixinMouseHandler` skips hiding and showing the cursor when the last input type switches between keyboard and mouse
  (`MouseHandler#onInputTypeChanged`), so simulated key presses don't hide the real cursor. The game still tracks that state as usual.

### Testing with an early loading window

Without an early loading window, NeoForge skips most of its window handover (`EarlyWindowHandoff#completeWindowHandoff`), which moves
and resizes the game window inside the `Minecraft` constructor, before `Minecraft.gui` exists. To test code that runs there, like
FancyMenu's resize hooks, run NeoForge with the early loading window of Drippy Loading Screen. NeoForge's own window (`fmlearlywindow`)
can't be hidden, so never use it for tests.

```bash
cp ../drippy-26.4.0/earlywindow/build/libs/drippyloadingscreen-earlywindow-1.0.0.jar run_client_test/mods/
FANCYMENU_TEST_EARLY_WINDOW=drippy_early_window FANCYMENU_TEST_RUN_DIR=run_client_test JAVA_HOME=$(/usr/libexec/java_home -v 25) sh offscreen_client.sh neoforge
```

- Build the jar in the `drippy-26.4.0` workspace with `sh gradlew :earlywindow:shadowJar` and put it into the `mods` folder of a separate
  game instance. It's an early loading window only, so the instance doesn't get the Drippy mod.
- With `FANCYMENU_TEST_EARLY_WINDOW` set, the script sets `earlyWindowControl = true` and `earlyWindowProvider` to its value in
  `<game directory>/config/fml.toml` for the run, instead of turning the early loading window off.
- The script always sets `DRIPPY_TEST_OFFSCREEN=true`, which creates Drippy's early window hidden and not focusable. The game log contains
  `[DRIPPY LOADING SCREEN] Off-screen test client mode is active!` when it works.
- The early window hands over to Minecraft when the log shows `[DRIPPY LOADING SCREEN] The early loading screen keeps drawing on Minecraft's window`.

### Writing in-game tests

- The game still renders into its render targets, so screenshots (`Screenshot.grab()`, `Screenshot.takeScreenshot()`) work as usual.
- The hidden window gets no input from the OS. Simulate input through the game's real input handlers instead,
  for example `KeyboardHandler#keyPress` with the key of the `KeyMapping` you want to trigger.
- Mouse moves and drags only reach the screen while `Minecraft#isWindowActive()` is true (`MouseHandler#onMove` and
  `#handleAccumulatedMovement` check it). It reads `Window#isFocused()`, which starts as `true` and only changes through focus events
  of the window, so simulated moves and drags work as they are. If a test sees them ignored, check `isWindowActive()` first.
  Mouse buttons and scrolling don't depend on it.
- Widgets are only hovered while the last input type is the mouse (`Minecraft#getLastInputType()`). A simulated Tab press in a screen
  switches it to a keyboard type, and so do arrow, Space and Enter presses while the screen doesn't capture text input (`Screen#isInputCaptured()`).
  A simulated click or scroll switches it back, and so does moving the pointer more than 7 GUI pixels away from where it was when the keyboard took over.
- The game still keeps track of the mouse being grabbed or released, only the real cursor stays untouched.
  Never call window or cursor functions of SDL from test code (showing, raising or focusing the window, moving the cursor).
- There is no window to close, so test code has to call `Minecraft#stop()` when it's done. If a run hangs, stop its Gradle process.

## Decoration overlay preview

A dev-only harness in `customization/decorationoverlay/preview/` shows one decoration overlay on the title screen of an off-screen
test client, takes screenshots and stops the game. Use it to compare an overlay with its mockup and to check the Layers setting.
It only runs in off-screen test clients and is controlled by environment variables:

| Variable | Meaning |
| --- | --- |
| `FANCYMENU_OVERLAY_PREVIEW` | **Required.** Identifier of the overlay type (the builder's identifier), for example `snowfall`. A wrong one logs the known types. |
| `FANCYMENU_OVERLAY_PREVIEW_OUT` | **Required.** Absolute folder for the screenshots, outside of the game directory (for example your temp folder). |
| `FANCYMENU_OVERLAY_PREVIEW_LAYERS` | `background_and_foreground`, `only_background` or `only_foreground`. Default: the overlay's default. |
| `FANCYMENU_OVERLAY_PREVIEW_PROPERTIES` | Overlay properties as in layout files, `key=value` pairs separated by `;`, for example `amount=200;size=2;look=simple`. |
| `FANCYMENU_OVERLAY_PREVIEW_SHOTS` | Comma-separated seconds after the overlay first rendered, for example `1,3.5,8`. Default: `3`. |
| `FANCYMENU_OVERLAY_PREVIEW_INPUT` | Simulated input, entries `<seconds>:<action>[:<arguments>]` separated by `;`: `move:x,y` moves the pointer to a GUI position, `click:x,y` moves there and left-clicks, `click_widget:<id or label>` clicks the middle of a widget (FancyMenu widget identifier like `mc_titlescreen_options_button`, or its label), `title` opens the preview title screen again (after a click opened another screen), `set:key=value` sets an overlay property while it runs, like switching an option in the editor (for example `set:grass=false`). |
| `FANCYMENU_OVERLAY_PREVIEW_SIZE` | Screen size in GUI pixels. Default: `480x270`, the size of the mockup stage. |
| `FANCYMENU_OVERLAY_PREVIEW_GUI_SCALE` | GUI scale. Default: `4`. The hidden window gets sized to size times scale (1920x1080 by default). |
| `FANCYMENU_OVERLAY_PREVIEW_BACKGROUND` | `#RRGGBB` color of a plain backdrop (default `#1B2231`), or `panorama` for the vanilla title background. |
| `FANCYMENU_OVERLAY_PREVIEW_SHOT_SCALE` | `gui` (default): one image pixel per GUI pixel, so the images compare 1:1 with `node shot.js <id> out.png --scale 1` of the mockup. `full`: framebuffer size. |
| `FANCYMENU_OVERLAY_PREVIEW_SEED` | Seed for `PixelRandom.create()`, so overlays build the same random setup every run. |
| `FANCYMENU_OVERLAY_PREVIEW_NAME` | Start of the screenshot file names. Default: `<overlay>_<layers>`. |

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 25)
FANCYMENU_TEST_RUN_DIR=run_client_test \
FANCYMENU_OVERLAY_PREVIEW=snowfall \
FANCYMENU_OVERLAY_PREVIEW_LAYERS=only_background \
FANCYMENU_OVERLAY_PREVIEW_OUT="$TMPDIR/overlay-preview" \
FANCYMENU_OVERLAY_PREVIEW_SHOTS=2,5 \
FANCYMENU_OVERLAY_PREVIEW_INPUT="3:move:240,100;6:click_widget:mc_titlescreen_options_button" \
sh offscreen_client.sh fabric
```

- Screenshots land in the output folder as `<name>_<seconds>s.png`, for example `snowfall_only_background_002.00s.png`.
- The log gets `[CHECK]` lines: the setup (overlay, Layers, properties), the preview screen once the overlay first rendered
  (GUI size, GUI scale, framebuffer), every screenshot (file, screen, quads per frame of pixel overlays, live toolkit textures),
  every click (the widget under the pointer and the screen afterwards; `click_widget` fails when the screen stayed the same, so use it
  on widgets that open another screen to prove that clicks still reach widgets), `update once per frame` and
  `background and foreground pass per frame` (update, frame and pass counts of the run, and the frame rate on the preview screen),
  and `overlay preview finished: PASS` or `FAIL <n> failed checks` at the end. Then the game stops on its own.
  `grep "\[CHECK\]"` the run's output, it's all there.
- The title screen shows only a temporary in-memory layout: the overlay, the backdrop and a forced GUI scale. The preview hides the
  other layouts of the title screen and never saves anything, so it leaves the layouts and the customizable screens of the game
  directory as they were. Global customizations of the instance still apply, so a clean instance (`FANCYMENU_TEST_RUN_DIR`, see above)
  gives the cleanest pictures.
- Clicking "Quit Game" stops the game, so don't. After `title`, send a `move` again before checking anything that reacts to the pointer:
  the new screen doesn't get the old pointer position.
- Overlays get their real frame times (at most 0.1 seconds per update), so they move at the same speed at any frame rate.
  Below 10 fps they slow down, so check the `fps` of the frame checks when motion looks off.

## Window preview

A dev-only harness in `util/window/preview/` opens one FancyMenu window on the title screen of an off-screen test client, simulates mouse
and keyboard input, takes screenshots and stops the game. Use it to look at windows, value editors of actions and requirements, and
anything else that opens in a PiP window. It only runs in off-screen test clients and is controlled by environment variables:

| Variable | Meaning |
| --- | --- |
| `FANCYMENU_WINDOW_PREVIEW` | **Required.** What to open: `manage_variables` (the Manage Variables window), `action:<identifier>` (the value editor of an action, for example `action:set_variable`), `requirement:<identifier>` (the value editor of a requirement) or `opener:<fully.qualified.Class>#<method>` (calls a public static method without parameters that opens a window, for anything else). |
| `FANCYMENU_WINDOW_PREVIEW_OUT` | **Required.** Absolute folder for the screenshots, outside of the game directory. |
| `FANCYMENU_WINDOW_PREVIEW_VALUE` | Value of the action or requirement instance whose editor gets opened. Default: the preset of the action or requirement. |
| `FANCYMENU_WINDOW_PREVIEW_VARIABLES` | JSON object that replaces **all** variables of the game directory before the window opens. Arrays become list variables, everything else text variables, for example `{"fruits":["apple","banana"],"name":"Steve"}`. Default: the variables stay as they are. |
| `FANCYMENU_WINDOW_PREVIEW_SHOTS` | Comma-separated seconds after the window opened, for example `1,3.5`. Default: `2`. |
| `FANCYMENU_WINDOW_PREVIEW_INPUT` | Simulated input, entries `<seconds>:<action>[:<arguments>]` separated by `;`: `move:x,y`, `click:x,y`, `right_click:x,y`, `double_click:x,y`, `drag:x1,y1,x2,y2` (left button), `scroll:x,y,amount` (positive scrolls up), `key:<key>` (letters, digits, `enter`, `escape`, `tab`, `backspace`, `delete`, `space`, `up`, `down`, `left`, `right`, `home`, `end`, `page_up`, `page_down`, `f1` to `f12`, with `shortcut+` (Cmd on macOS, Ctrl elsewhere), `ctrl+`, `shift+`, `alt+` or `cmd+` in front, like `shortcut+z`; letters and digits press the key that types them in the system's keyboard layout, like UIs match shortcuts) and `type:<text>` (types into whatever has the focus, write a `;` in the text as `\;`). Positions are GUI pixels. An input starts once the one before it is done. |
| `FANCYMENU_WINDOW_PREVIEW_SIZE` | Screen size in GUI pixels. Default: `960x540`. |
| `FANCYMENU_WINDOW_PREVIEW_GUI_SCALE` | GUI scale. Default: `2`. The hidden window gets sized to size times scale (1920x1080 by default). |
| `FANCYMENU_WINDOW_PREVIEW_NAME` | Start of the screenshot file names. Default: the target. |

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 25)
FANCYMENU_TEST_RUN_DIR=run_client_test \
FANCYMENU_WINDOW_PREVIEW=manage_variables \
FANCYMENU_WINDOW_PREVIEW_OUT="$TMPDIR/window-preview" \
FANCYMENU_WINDOW_PREVIEW_VARIABLES='{"fruits":["apple","banana","cherry"],"player_name":"Steve"}' \
FANCYMENU_WINDOW_PREVIEW_SHOTS=1,3 \
FANCYMENU_WINDOW_PREVIEW_INPUT="2:right_click:300,200" \
sh offscreen_client.sh fabric
```

- Screenshots land in the output folder at framebuffer size as `<name>_<seconds>s.png`, for example `manage_variables_002.00s.png`.
- The log gets `[CHECK]` lines: the setup, the variables, the opened window (its title, GUI size and scale), every input (the open windows
  afterward, front to back, with a `*` at the focused one), every screenshot, the result of an action or requirement editor when it gets
  closed with Done or canceled (`editor result`), and `window preview finished: PASS` or `FAIL <n> failed checks` at the end. Then the game
  stops on its own. `grep "\[CHECK\]"` the run's output, it's all there.
- Variables you replace stay in the game directory, so use a separate game instance (`FANCYMENU_TEST_RUN_DIR`) for previews.
- Input goes through the game's own input handlers, so it reaches windows like real input. Checks that read the real key state from SDL
  (`Minecraft#hasShiftDown()`, `#hasControlDown()`, `#hasAltDown()`) don't see simulated modifiers. Only the modifiers of the key events
  carry them, so code that should be testable reads modifiers from its events.
- Opener methods are for temporary test code: remove them when you are done.

## Video preview

A dev-only harness in `util/video/preview/` plays a video with the player of `util/video/player/` in an off-screen test client, on a plain
screen or in a test world. It controls the player at given times and checks what it does, takes screenshots, measures how well the video
keeps up, closes the video, checks that its threads end and stops the game. Use it after every change to the player, its decoders or its GPU
classes. It only runs in off-screen test clients and is controlled by environment variables:

| Variable | Meaning |
| --- | --- |
| `FANCYMENU_VIDEO_PREVIEW` | **Required.** The video: absolute path of a file, `http://` or `https://` URL, or a resource location like `mypack:videos/intro.webm`. |
| `FANCYMENU_VIDEO_PREVIEW_OUT` | **Required.** Absolute folder for the screenshots, outside of the game directory. |
| `FANCYMENU_VIDEO_PREVIEW_PLACE` | `gui` (default): on a plain screen, as large as possible, with a line of text below it. `world`: on a flat canvas in a new flat world, with a stone wall behind it and a pillar and red glass in front of it. |
| `FANCYMENU_VIDEO_PREVIEW_ACTIONS` | What happens, entries `<seconds>:<action>[:<argument>]` separated by `;`. For the player: `play`, `pause`, `stop`, `seek:<seconds>`, `seek_fast:<seconds>` (key frame before it), `step` (next picture), `speed:<0.25 to 2>`, `volume:<0 to 1>`, `loop:<true or false>`, `mute:<true or false>`, `close`, `open:<video>` (closes the current video and opens another one, without playing it). For the game: `reload_resources`, `reload_sounds` (the sound engine), `resize:<width>x<height>` (the window, in GUI pixels), `quit` (stops the game without closing the video, like a player who quits while it plays, and skips everything after it). For the test world: `camera:<near, far or angle>`, `time:<day or night>` and `screen:<true or false>` (opens or closes the plain screen on top of the world, so the video is on both). Default: `0:play`. |
| `FANCYMENU_VIDEO_PREVIEW_SHOTS` | Comma-separated seconds after the video got loaded, for example `1,3.5`. Default: `2`. |
| `FANCYMENU_VIDEO_PREVIEW_SIZE` | Screen size in GUI pixels. Default: `960x560`, which shows 1920x1080 videos in exactly their own size on the plain screen, because the text needs 20 GUI pixels. |
| `FANCYMENU_VIDEO_PREVIEW_GUI_SCALE` | GUI scale. Default: `2`. The hidden window gets sized to size times scale. |
| `FANCYMENU_VIDEO_PREVIEW_BACKGROUND` | `#RRGGBB` color around the video on the plain screen. Default: `#1B2231`. |
| `FANCYMENU_VIDEO_PREVIEW_NAME` | Start of the screenshot file names. Default: file name of the video and the place. |

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 25)
FANCYMENU_TEST_RUN_DIR=run_client_test \
FANCYMENU_VIDEO_PREVIEW=/absolute/path/to/video.webm \
FANCYMENU_VIDEO_PREVIEW_OUT="$TMPDIR/video-preview" \
FANCYMENU_VIDEO_PREVIEW_ACTIONS="0:play;2:pause;3:step;4:seek:8.5;4.5:play;7:reload_sounds" \
FANCYMENU_VIDEO_PREVIEW_SHOTS=1,3.5,6 \
sh offscreen_client.sh fabric
```

- Screenshots land in the output folder at framebuffer size as `<name>_<seconds>s.png`, for example `video.webm_gui_003.50s.png`.
- The log gets `[CHECK]` lines: the setup with the graphics backend, every opened video (size, frame rate, duration, audio, how long opening
  took, and the problem if it can't get played), every action with the state, time and picture time before and after it and how long it took,
  and every screenshot with the time of the picture it shows. At the end: `playback` (shown, skipped and late pictures, the largest difference
  between the clock and the picture, and how many new pictures every second had), `frames` (frame rate of the game and how long the render
  thread worked on the video per frame), `threads after closing`, `heap`, `graphics errors` (from the log and from OpenGL itself),
  `errors in the log` (only the ones that have to do with FancyMenu), and `video preview finished: PASS` or `FAIL <n> failed checks`. Then the game stops on its own.
  `grep "\[CHECK\]"` the run's output, it's all there.
- Every action gets checked, for example that a seek shows the picture of the new time. If the next action starts before that's done,
  the first one doesn't get checked, so leave some time between them, or don't to test fast changes. Put a `play` at least a second after an `open`.
- The picture time of a screenshot tells which frame of the video has to be on it. To check the colors, compare it with the same frame of
  another decoder, like `ffmpeg -ss <picture time> -i video.webm -frames:v 1 frame.png`. A video that isn't scaled should look nearly the same.
- `playback` fails when more than 2% of the pictures come too late or not at all. The decoder is slow until Java compiled it, so the first
  one or two seconds after starting the game can have gaps. On a busy computer, everything can. `pictures per second` shows when it happened.
  Right after a seek, or after the video was invisible (like behind the loading screen of a resource reload), nothing gets counted until the
  picture fits to the clock again, for one second at most. Skipped pictures can't get counted for videos that don't tell their frame rate.
- Videos that can't get played fail the `video` check on purpose, and the plain screen shows the message that users get.
- The test world only exists during the run. The preview deletes it when the game stops, or at the start of the next run if a run got killed.
  The hook that draws the video in the world (`MixinLevelRenderer_VideoPreview`) only gets applied when `FANCYMENU_VIDEO_PREVIEW` is set.
- Everything the previews have in common, like waiting for the game, sizing the window and taking screenshots, is in `util/preview/`.
  Extend `AbstractPreview` there for new previews.

## Recording showcase GIFs

Showcase GIFs for the docs (like the one of the Profiles feature) get recorded by a temporary automation class in an off-screen client,
then the cursor gets drawn onto the frames and the frames get encoded. The automation is no permanent part of the mod, so write a new one
for each showcase, following what worked before:

### Instance

- Record in a separate game instance (`FANCYMENU_TEST_RUN_DIR`, see above), so the showcase starts clean and the dev instance stays untouched.
  Give its `options.txt` `onboardAccessibility:false` and `panoramaScrollSpeed:0.0` (a moving panorama changes every pixel of
  every frame, which makes GIFs huge).
- A fresh instance needs nothing closed before recording starts: off-screen clients don't open the "Welcome to FancyMenu!" window,
  which would block all other input. Never close that window from test code, see above.
- A take changes the instance (profiles, layouts, options). After the first launch, clone `config/fancymenu` and `fancymenu_data`
  into a snapshot folder and restore them before every take, so all takes start from the same state.
- If the showcase switches to other FancyMenu options (profiles bring their own `options.txt`), give the instance the same
  `ui_scale_v2` and `enable_ui_blur` values, otherwise the whole UI jumps to another size mid-GIF.

### Automation

- Register a listener for `ClientTickEvent.Pre` from the client init when an environment variable is set, and run a script of small
  steps (wait, wait until, move, click, type, drag) on it. Log every step as `[CHECK] name: PASS/FAIL`, so failed takes are easy to spot.
- Size the window with `Window#setWindowed(1280, 720)`. On Retina displays its framebuffer is 2560x1440, so set the GUI scale to
  `2 * Window#getPixelDensity()` and call `Minecraft#resizeGui()` to get the GUI of a 1280x720 window at GUI scale 2.
- Simulate input through the real handlers, with positions in window coordinates (GUI coordinates times `getScreenWidth()` divided by
  `getGuiScaledWidth()`):
  - `MouseHandler#onMove(handle, x, y, dx, dy)` every tick while the cursor moves, on an eased and slightly curved path.
  - `MouseHandler#onButton(handle, new MouseButtonInfo(button, 0), 1 or 0)`, with SDL button numbers: 1 is left, 3 is right.
    Release the button one tick after pressing it.
  - `KeyboardHandler#charTyped(handle, new CharacterEvent(codepoint))` for typing. Select all is
    `keyPress(handle, 1, new KeyEvent(InputConstants.KEY_A, 'a', InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER, false))`, then the same with action 0.
  - File drag and drop: `FileDragTracker.onDragBegin()`, then `onDragPosition(x, y)` every tick, then `onDragEnd()` and
    `MouseHandler#onDrop(paths)`. Don't move the mouse while dragging, because SDL doesn't either.
- Resolve click targets from the widget objects when the move starts, never from hardcoded positions. Reflection is fine in temporary code:
  - Menu bar entries (`MenuBar#getEntry`) have `x`, `y`, `height` and `getWidth()` in the space of `MenuBar.getRenderScale()`.
  - Context menu entries (`ContextMenu#getEntry`) have `x`, `y` and `width` in the space of `UIBase.calculateFixedRenderScale(menu.getScale())`.
    The open context menu is `ContextMenuHandler.INSTANCE.getCurrent()`.
  - Widgets of a PiP window body are in body coordinates: GUI position = `getBodyX()` + local position * `getScreenRenderScaleFactor()`
    (private). The window close button is at `getCloseButtonX()`/`getButtonY()` (private).
  - FancyMenu's `UIIconButton` is no `AbstractWidget`, so read the bounds through its own `getX()`, `getY()`, `getWidth()`, `getHeight()`.

### Frames

- Capture in `ClientTickEvent.Pre`: at that point the main render target still holds the last completely rendered frame, including
  the deferred GUI pass. Capturing during screen rendering misses the GUI. Every second tick gives 10 fps, which is enough for UI showcases.
- `Screenshot.takeScreenshot(minecraft.gameRenderer.mainRenderTarget(), callback)` reads back asynchronously, so write the PNGs on
  a thread pool. Store the cursor state that was active when the captured frame got rendered (the state at the end of the previous tick)
  as one JSON line per frame.
- The readbacks finish in later frames. Calling `Minecraft#stop()` while one is pending crashes the game on close
  ("Cannot close a surface while it is acquired"), so keep ticking until all frames got written, then stop.

### Post-processing and encoding

- Draw the cursor afterwards, with hand-made pixel art sprites: scale the frames down to 1280x720 first (Lanczos), then paste the sprites
  at integer positions, so they stay crisp. Click ripples and the dragged file (icon, copy badge, file name) get drawn there too.
- GIFs store the changed rectangle of every frame. Animated menus with moving parts all over the screen make that rectangle the whole
  frame, which was most of the size of the first Profiles takes (9.9 MB). Keep those parts short and put them at the end.
- Freeze pixels that change less than a small threshold (~7 of 255) between frames, so blur shimmer doesn't count as change.
- Encode with one palette for the whole GIF and small per-frame rectangles, then let gifsicle optimize:

```bash
ffmpeg -framerate 10 -i c_%05d.png -vf "palettegen=max_colors=256:stats_mode=diff:reserve_transparent=1" palette.png
ffmpeg -framerate 10 -i c_%05d.png -i palette.png -lavfi "paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle" -loop 0 raw.gif
gifsicle -O3 --lossy=20 raw.gif -o showcase.gif
```

- A 35-second 1280x720 showcase ends up at about 4 MB this way. Higher `--lossy` values barely save more and blur text edges.
