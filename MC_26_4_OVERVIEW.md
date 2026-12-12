# Minecraft 26.4 Overview

What changed from Minecraft 26.3 to 26.4 for mod code, and what to use now instead of the 26.3 way.
It focuses on the areas Keksuccino's mods use most (rendering, textures, GUI, input, window, sound, build setup).
It is no complete changelog: about 2200 of 7500 Minecraft source files changed.

The full sources are in `.MINECRAFT_SOURCES/26.4/` (`minecraft/fabric`, `minecraft/neoforge`, and Sodium 0.9.4 and Iris 1.12.4 in `libraries`).
Diff them against `.MINECRAFT_SOURCES/26.3/` to check anything that isn't covered here.
`minecraft/neoforge` only has the Minecraft classes as NeoForge patches them. NeoForge's own classes (`net.neoforged.*`) are in the
`neoforge-26.4.0.19-beta-universal.jar` of the Gradle cache (`javap` them).

## Build setup

| | 26.3 | 26.4 |
| --- | --- | --- |
| Minecraft | `26.3` | `26.4` (Java 25, like 26.3) |
| Gradle | 9.7.1 | 9.9.4 (Loom 1.20 needs at least 9.9) |
| Fabric Loom | 1.18.2 | 1.20.1 |
| Fabric Loader | 0.19.5 | 0.20.1 (Fabric API needs at least 0.20.0) |
| Fabric API | 0.160.7+26.3 | 0.169.3+26.4 |
| Mod Menu | 21.0.0-beta.1 | 22.0.0-rc.1 |
| NeoForge | 26.3.0.4-beta | 26.4.0.19-beta |
| FML (`loaderVersion` in `neoforge.mods.toml`) | 12 | 13 |
| NeoGradle | 7.1.39 | 7.1.39 |
| Mixin (`net.fabricmc:sponge-mixin`) | 0.17.3+mixin.0.8.7 | 0.17.5+mixin.0.8.7 (both loaders ship it) |
| MixinExtras | 0.5.4 | 0.5.5 (both loaders ship it) |
| ASM | 9.10.1 on both loaders | 9.10.1 on Fabric, 9.11 on NeoForge |
| Resource pack format (`pack.mcmeta`) | 97.1 | 104.0 |
| Data pack format | 121.0 | 129.0 |

- Fabric API removed no modules. It added `fabric-advancement-api-v1` and `fabric-mod-protocol-api-v1`.
- NeoForge `26.4.0.21-beta` is out too (December 11). Konkrete, Melody and Rinku build against `26.4.0.19-beta`, which is the minimum NeoForge
  version they require, because `neoforge.mods.toml` uses `neoforge_version` as the lower bound.
- Minecraft `26.4.1` is a release candidate (`26.4.1-rc-1`, December 10), and Fabric API already has `0.169.3+26.4.1` for it.
  Mod Menu `22.0.0-rc.1` is the only Mod Menu build for 26.4.
- LWJGL and JNA now come as Mojang builds (`3.4.3-mojang`, `5.19.1-mojang`). Nothing changes for mod code.
- Loom 1.20 resolves every module dependency of the main compile and runtime classpath configurations a second time, to read mod metadata
  (usage `fabric-loom-source-mod-metadata`). Maven dependencies just get skipped there, but a jar from an Ivy repository without Gradle
  metadata (`metadataSources { artifact() }`, like Rinku's JCEF jar from GitHub releases) fails the project configuration with
  `No variants of ... match the consumer attributes`. Keep such jars out of the classpath configurations (no `compileOnly.extendsFrom(...)`)
  and add the resolved files to the source sets instead: `sourceSets.main.compileClasspath += myResolvableConfiguration` (see Rinku's root `build.gradle`).
- The same happens to jars from a `flatDir` repository (`compileOnly "flatdir:name:version"`). Add local jars as file
  dependencies instead: `compileOnly files("libs/name-version.jar")`.
- Fancy Entity Renderer 0.6.1 for 26.4 is on Crystal Nest's maven (`https://maven.crystalnest.it`):
  `it.crystalnest:fancy-entity-renderer-common`/`-fabric`/`-neoforge` with the version `26.4-0.6.1`. Compared to the 0.5.4 API,
  `FancyPlayerWidget` lost `PLAYER_CROUCHING_HEIGHT` and got `String` overloads for hand items and wearables.

## Textures

The texture classes are gone: `AbstractTexture`, `SimpleTexture`, `DynamicTexture`, `ReloadableTexture`, `MipmappedTexture`,
`CubeMapTexture`, `TickableTexture` and `Dumpable`. The `TextureManager` now keeps a `TextureProvider` for every location:

- `TextureProvider<Resources, Handle>` loads a texture (`prepareState`, `createTexture`) and frees it again (`releaseTexture`).
- `TextureHandle` is what you draw with: `textureView()` and `sampler()`.
- `TextureResources` is the usual handle: a record of `GpuTexture`, `GpuTextureView` and `GpuSampler`, which you `close()` yourself.

| 26.3 | 26.4 |
| --- | --- |
| `textureManager.register(id, texture)` | `textureManager.registerProvider(id, provider)`. It releases the old provider of the location. |
| `new DynamicTexture(label, image)` + `register` | `TextureResources res = TextureResources.from2dImage(label, image)` and `registerProvider(id, new ExternalTextureProvider(res))` |
| `dynamicTexture.setPixels(image)` + `upload()` | `image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), res.texture())` (same size only), or a new `TextureResources` |
| `SimpleTexture` (texture from a resource pack) | Nothing to do: `getTexture(id)` registers `TextureProvider2d.INSTANCE` for unknown locations. Register it yourself to load it early (see `TitleScreen`). |
| `MipmappedTexture` / `CubeMapTexture` | `TextureProviderMipped2d(mipLevels)` / `CubemapTextureProvider` |
| `getTexture(id).getTextureView()` / `.getSampler()` | `getTexture(id).textureView()` / `.sampler()` |
| `textureManager.release(id)` | Unchanged |

- **Ownership changed.** A texture given to `register` belonged to the `TextureManager`, which closed it.
  `ExternalTextureProvider.releaseTexture` does nothing, so whoever created the `TextureResources` closes them:
  `textureManager.release(id)` and then `res.close()` (see `MapTextureManager.MapInstance#close` and `SkinTextureDownloader`).
- `TextureResources.from2dImage` copies the image to the GPU and doesn't keep it, so close the `NativeImage` afterwards
  (vanilla does `try (image) { ... }`). A `DynamicTexture` kept its image.
- `from2dImage(label, image)` uses a repeating, nearest-filtered sampler. Pass a sampler from `RenderSystem.getSamplerCache()` for others.
  `DynamicTexture` used the same one. An `AbstractTexture` subclass that didn't set its own sampler was linear-filtered when magnified:
  `getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.REPEAT, FilterMode.NEAREST, FilterMode.LINEAR, false)` keeps that look.
- A texture that you create and replace yourself (for example one that changes its size) can implement `TextureHandle` and get registered once
  with `new ExternalTextureProvider(handle, dumper)`. The `TextureManager` hands out that same handle object for the location, also after resource
  reloads (checked in game on 26.4), so only the view inside it has to change. See Rinku's `RinkuDirectTexture`.
- `ExternalTextureProvider(TextureResources)` only dumps the texture (`F3 + S`) when it has the copy-source usage. A handle of your own needs a
  `Dumper` (a no-op one for textures that can't get copied).
- `CubemapTextureProvider` never dumps.
- `TextureManager#getTexture` loads a location that got registered without a texture (like `registerProvider(id, TextureProvider2d.INSTANCE)`)
  on first use, so the 26.3 "Texture view does not exist" until the next reload can't happen anymore.
- `NativeImage#writeToGpuTexture(encoder, texture, mipLevel, layer, x, y)` always uploads the whole image. For parts of a texture, use the
  `ByteBuffer` `CommandEncoder#writeToTexture`, which needs tightly packed rows. Vulkan copies that buffer to staging memory right away,
  so it can be reused right after the call.
- FancyMenu keeps the pixels of a dynamic texture on the CPU side like `DynamicTexture` did through its own `DynamicGpuTexture`, a
  `TextureHandle` registered through `ExternalTextureProvider` that its owner releases and then closes.
- Konkrete: `RenderUtils.register(String, AbstractTexture)` is now `RenderUtils.register(String, TextureProvider<?, ?>)`.

## Render pipelines

- `com.mojang.renderpearl.api.pipeline.RenderPipeline` moved to `com.mojang.blaze3d.pipeline.RenderPipeline`, together with a new `PipelineBuilder`,
  `GlslCompiler` and `ShaderSource`. `RenderPipeline.builder(snippets...)` and `RenderPipeline.Snippet` work like before.
- `VertexFormat` and `VertexFormatElement` moved from `com.mojang.renderpearl.api.vertex` to `com.mojang.blaze3d.vertex`.
- `net.minecraft.client.renderer.RenderPipelines` moved to `net.minecraft.client.renderer.pipeline.RenderPipelines`. Only 17 of its
  102 `RenderPipeline` constants are left. The others get built from a variant through factory methods like `RenderPipelines.gui(new GuiParameters(variant))`
  and `RenderPipelines.text(...)`, with the variants in `net.minecraft.client.renderer.pipeline.variant`.
- `RenderSystem.getCompiledPipelineNullable(pipeline)` also takes a `RenderPassLayout.Subpass` now (`renderPass.activeSubpass()`).
  `ScissorState` moved to `com.mojang.renderpearl.util`.
- `ColorTargetState` lost its format: `new ColorTargetState(Optional<BlendFunction>, writeMask)`. The attachment formats come from the
  `RenderPassLayout` of the render pass (`RenderPassLayout.simple(name, formats...)`, or `RenderPassLayouts.COLOR_ONLY`, `COLOR_DEPTH`,
  `DEPTH_ONLY`). The frontend throws when an attachment doesn't have the format of the layout or the pipeline's subpass doesn't fit.
- The GUI draws in a `COLOR_ONLY` pass without depth, so GUI pipelines must not have a depth state. `GuiRenderer#enableScissor` is
  `tryEnableScissor` now, which returns `false` for an empty box, and the draw gets skipped then.
- `PipelineCache(PipelineBuilder, ShaderSource)` with `get(pipeline, subpass)`; the builder comes from `RenderSystem.getPipelineBuilder()`.
  `ShaderType#idConverter()` is gone: `new FileToIdConverter("shaders", type.getExtension())`. `SPIRVModule(name, spv, type, entryPoint)`.
- `core/screenquad.vsh` is gone, use `core/screentriangle` (same `texCoord` output). `RenderPipelines.POST_PROCESSING_SNIPPET` is gone
  too: `GLOBALS_SNIPPET` plus `PrimitiveTopology.TRIANGLES`.
- The new `PipelineValidator` checks that the vertex outputs match the fragment inputs (location, type, `flat`) and that every vertex
  attribute has a buffer element. A pipeline that fails it only logs "Couldn't compile pipeline" and compiles to `null`.
- Vanilla GUI shaders use `#include <minecraft:dynamictransforms.glsl>`, and the fallback cache of `GameRenderer#preloadUiShader` resolves includes.
- `RenderPipelines.precompiled(...)` is private on NeoForge (Fabric's transitive access widener makes it public).
- `RenderPipelines.PANORAMA` is precompiled for `RenderPassLayouts.COLOR_ONLY`, like the rest of the GUI (see `CubeMap`).
- `RenderSystem.enableScissorForRenderTypeDraws(...)`/`disableScissorForRenderTypeDraws()` are gone, render types don't cut what they draw.
  Cut a draw through the `RenderPass.RenderArea` of its render pass instead (both backends set the scissor to it, Y counted from the
  bottom like the old scissor), see `GuiItemAtlas#drawToSlot`.
- `CommandEncoder#createRenderPass(...)` takes a `RenderPassLayout` after the label now (`RenderPassLayouts.COLOR_DEPTH` for the main
  render target with depth, `COLOR_ONLY`, ...), and optionally a `RenderPass.RenderArea` at the end.

### GUI drawing

`GuiGraphicsExtractor` methods (`blit`, `blitSprite`, `fill`, ...) take a `net.minecraft.client.gui.GuiPipeline` instead of a `RenderPipeline`:

| 26.3 (`RenderPipelines.`) | 26.4 (`GuiPipeline.`) |
| --- | --- |
| `GUI` | `DEFAULT` |
| `GUI_TEXTURED` | `TEXTURED` |
| `GUI_TEXTURED_PREMULTIPLIED_ALPHA` | `TEXTURED_PREMULTIPLIED_ALPHA` |
| `GUI_OPAQUE_TEXTURED_BACKGROUND` | `OPAQUE_TEXTURED_BACKGROUND` |
| `GUI_INVERT` | `INVERT` |
| `GUI_TEXT_HIGHLIGHT` | `TEXT_HIGHLIGHT` |
| `GUI_NAUSEA_OVERLAY` | `NAUSEA_OVERLAY` |
| `GUI_TEXT` / `GUI_TEXT_GRAYSCALE` | `TEXT` / `TEXT_GRAYSCALE` |

- New: `VIGNETTE`, `CROSSHAIR`, `MOJANG_LOGO` and `END_PORTAL`.
- Custom pipelines: `GuiPipeline.of(() -> myRenderPipeline)` or `GuiPipeline.of(guiRenderPipelineVariant)`. Create each `GuiPipeline` once
  and keep it in a constant: it builds its pipeline lazily and caches it, and its creation order is its sort key.

## Graphics backend

- **Vulkan is the default now.** `PreferredGraphicsApi.DEFAULT` tries Vulkan first and falls back to OpenGL (26.3 tried OpenGL first).
  On macOS, dev clients run on Vulkan through MoltenVK. To test the OpenGL backend, set `preferredGraphicsBackend:"opengl"` in the
  `options.txt` of the game directory.
- `com.mojang.renderpearl.backend.opengl.GlTexture` isn't public anymore. To get the OpenGL id of a `GpuTexture`, use the public interface it
  implements: `texture instanceof FrameBufferAttachment attachment ? attachment.glId() : 0` (0 on Vulkan).
- `CommandEncoder#writeToTexture(GpuTexture, NativeImage, ...)` is gone (use `NativeImage#writeToGpuTexture`). The `ByteBuffer` version
  `writeToTexture(texture, buffer, mipLevel, layer, x, y, width, height)` is unchanged.
- `CommandEncoder#copyTextureToBuffer` lost its `Runnable` callback. Wait for the copy with `RenderSystem.queueFencedTask` (see `Screenshot#takeScreenshot`).
- `GpuDevice#createSurface` takes a `dxgi` flag, and `compilePipeline` takes a `CompiledRenderPipeline.CreateInfo` now.
- `GlTexture` and `GlDevice` are package-private (`GlTexture` has a protected constructor `(GlDevice, usage, label, format, width, height,
  depthOrLayers, mipLevels, glId, FrameBufferCache)`). Wrapping a texture ID of another library (like WaterMedia's) takes reflection or
  an access widener (Iris widens both). `FrontendGpuDevice.backend` holds the backend device, `GlDevice#frameBufferCache()` the cache.
- `GlTexture#close` and `GlTextureView#close` call `GlDevice.ensureCurrent()`, which makes the GL context current on the calling thread.
  Close GL textures on the render thread only.
- `GlStateManager` is one instance per device now, without the static `_bindTexture`. Raw GL code has to save and restore the
  texture binding itself (`glGetInteger(GL_TEXTURE_BINDING_2D)`).
- `CommandEncoder#clearColorAndDepthTextures` only clears whole textures now.
- Vulkan's `pushDescriptors` allocates and binds descriptor sets instead of using push descriptors, with a second image view and
  layout for input attachments.

## GUI

### Render methods lost their mouse and partial tick parameters

| 26.3 | 26.4 |
| --- | --- |
| `Renderable#extractRenderState(graphics, mouseX, mouseY, a)` | `extractRenderState(graphics)` |
| `AbstractWidget#extractWidgetRenderState(graphics, mouseX, mouseY, a)` | `extractWidgetRenderState(graphics)` |
| `Screen#extractBackground(graphics, mouseX, mouseY, a)` / `extractPanorama(graphics, a)` | `extractBackground(graphics)` / `extractPanorama(graphics)` |
| `Overlay#extractRenderState(graphics, mouseX, mouseY, a)` | `extractRenderState(graphics)` |
| `AbstractSelectionList#extractListItems` / `extractItem(graphics, mouseX, mouseY, a, entry)` | `extractListItems(graphics)` / `extractItem(graphics, entry)` |
| `Entry#extractContent(graphics, mouseX, mouseY, hovered, a)` | `extractContent(graphics, hovered)` |
| `AbstractWidget#extractTooltipForNextRenderPass(graphics, mouseX, mouseY)` | `extractTooltipForNextRenderPass(graphics)` |
| `GuiGraphicsExtractor#extractDeferredElements(mouseX, mouseY, a)` | `extractDeferredElements()` |

- Read them from the graphics instead: `graphics.mouseX()`, `graphics.mouseY()`, `graphics.partialTicks()` and `graphics.deltaTracker()`.
- `mouseX()` and `mouseY()` return `-1` inside `graphics.extractWithoutMouse(runnable)`, so nothing in there shows a hover state.
  Code that checks the mouse itself (instead of `isHovered()`) must handle `-1`.
- The mouse position of a `GuiGraphicsExtractor` is final (set by `Gui` for the whole frame), and `AbstractWidget#extractRenderState` takes
  the hover state from it. Code that rendered widgets or screens with a mouse position of its own (local coordinates of a window, a scaled
  or scrolled area) has nothing to pass anymore. FancyMenu overrides what `mouseX()`/`mouseY()` return while such parts render
  (`MixinGuiGraphicsExtractor` changes the field reads in both methods, so a suppressed mouse stays `-1`; see `GuiMouse`).
- Other changed render signatures: `AbstractButton#extractContents(graphics)`, `CommandSuggestions#extractRenderState(graphics)`
  (`CommandSuggestions` implements `Renderable` now), `AbstractContainerScreen#extractLabels/extractSlots(graphics)`, and the HUD's
  `extract...(graphics, deltaTracker)` methods lost the `DeltaTracker`.
- `GuiGraphicsExtractor#tooltip(font, lines, x, y, positioner, style, boolean extraSpaceAfterFirstLine)` takes an
  `int linesBeforeExtraSpace` instead (`0` for none, `1` for the old `true`).

### New update step

- New interface `net.minecraft.client.gui.components.Updatable` with `update(DeltaTracker)`. `Screen`, `Overlay`, `AbstractSelectionList`
  and the HUD implement it.
- `Gui#update()` is now `Gui#update(DeltaTracker)`. It updates the HUD, the overlay and the screen once per frame, before they get extracted.
  Put per-frame state changes (animations, scrolling) into `update`, and keep `extractRenderState` for drawing.

### Widgets and screens

- `AbstractWidget.visible` is `protected` now: use `isVisible()` and `setVisible(...)`. `EditBox` lost its own versions of both.
- `AbstractWidget#isHoveredOrFocused()` is now `isHighlighted()`, and it isn't `hovered || focused` anymore: it is the hover state while the
  last input was a mouse one and the focus while it was a keyboard one. `isHovered()` itself is only `true` while the last input type is
  a mouse one. New: `onStopHovering()`.
- `KeyEvent` got a fourth component, `boolean repeat` (`new KeyEvent(key, keycode, modifiers, repeat)`). `KeyboardHandler` doesn't
  switch the input type on repeated presses.
- `narrationPriority()` is now `narrationPriority(NarrationTrigger)` (`MOUSE`, `KEYBOARD` or `SYSTEM`).
  `NarrationPriority.of(focused, hovered, trigger)` gives `NONE` for mouse narration of an element that isn't hovered.
- `Button.builder(...)` returns a self-typed `Button.Builder<?>`, so subclasses can extend the builder.
- `EditBox`: new `setMaxWidth(int)` and `setCanChangeValue(boolean)`.
- `Screen#addRenderableOnly` is gone. Draw such elements in `extractRenderState`, or add them with `addRenderableWidget`.
- `Screen.INWORLD_HEADER_SEPARATOR` and `INWORLD_FOOTER_SEPARATOR` are gone. `MENU_LIST_BACKGROUND` and `INWORLD_MENU_LIST_BACKGROUND`
  are in `Screen` now (`INWORLD_MENU_LIST_BACKGROUND` was in `AbstractSelectionList`).
- `TextFieldHelper` is gone. The sign editor uses `EditBox`es now.
- `Screen` keeps a fourth list, `updatables` (filled by `addWidget` for `Updatable`s like `AbstractSelectionList`). Code that edits
  `children`/`renderables` directly has to keep it in sync, or removed lists still get `update()`. New: `Screen.extractBackgroundScreen(graphics, screen)`.
- `AbstractWidget#isMouseOver` also requires mouse input now.
- `ContainerEventHandler#mouseClicked` (and so every `Screen` and `AbstractContainerEventHandler`) returns what the child under the mouse
  returns now. In 26.3 it returned `true` as soon as there was a child under the mouse, also when that child ignored the click, so a click
  on a label or plain text was handled and didn't reach anything behind it. FancyMenu's `FocuslessContainerEventHandler` keeps the 26.3 way.
- `SpriteIconButton.CenteredIcon`/`TextAndIcon` are gone. `SpriteIconButton` extends the new `LoadingButton`, has a `DisplayState`
  (`ICON_ONLY`, `TEXT_ONLY`, `TEXT_AND_OFFSET_ICON`, `TEXT_AND_ICON`) and draws through `ScaledWidgetSprites#extractSprite`/`extractCenteredSprite`.
- `CycleButton`'s `OnValueChange`, `ValueListSupplier`, `DEFAULT_ALT_LIST_SELECTOR` and builder base moved to the new `AbstractCycleButton`.
- `GridLayoutTab` only has a no-arg constructor.
- `AbstractContainerScreen`: slots are `SlotWidget`s (`net.minecraft.client.gui.components.inventory`), the `hoveredSlot` field is gone,
  and `protected @Nullable SlotWidget getHoveredSlot()` finds it from the mouse position. The recipe book button of
  `AbstractRecipeBookScreen` is a private `RecipeBookToggleButton`.
- `LoadingOverlay` updates its progress and removes itself in `update(DeltaTracker)`, and extracts the screen it fades out to inside
  `graphics.extractWithoutMouse(...)`.
- `LevelLoadingScreen.extractChunksForRendering(...)` got a `boolean showCenter` parameter.
- The Pause screen's "Player Reporting" button is "Other Players" now (`menu.other_players`), and its disconnect and quit buttons are `DraftIconButton`s.
- `Gui#setScreen` sets the last input type to `MOUSE` (was `NONE`) when no screen was open, and only clears the old screen's focus when its
  input was captured.
- `Tab#getTabTitle()` is gone. The label goes to `MenuTabBar.Builder#addTab(Component label, Tab tab)` instead, and `addTabs(Tab...)` is gone.
  `Tab#getTabExtraNarration()` has a default now. `TabNavigationBar` can also group tabs by alignment (`addTabToGroup`) and stack them vertically.
- `ScrollableLayout(minecraft, content, maxHeight, ReserveStrategy)` is gone. `ScrollableLayout(minecraft, content, maxHeight)` uses
  `ReserveStrategy.BOTH` and a scrollbar spacing of 4 (change it with `setScrollbarSpacing`). The full constructor also takes the
  `ScrollbarSettings`, the spacing, the `ReserveStrategy` and a nullable `GroupNarration`.

## Input

- `MouseHandler#xpos()` and `#ypos()` are gone. Use `mouseHandler.getScaledXPos(window)` / `getScaledYPos(window)` for GUI coordinates
  (the same math as `xpos * guiScaledWidth / screenWidth`), or the static `MouseHandler.getScaledXPos(window, x)` for your own window coordinates.
  The raw window coordinates have no getter anymore and the fields are private (FancyMenu reads them through the accessor mixin `IMixinMouseHandler`).
- `MouseHandler#isLeftPressed()`, `isMiddlePressed()` and `isRightPressed()` are gone. Track the buttons yourself through `MouseHandler#onButton`
  (like Konkrete's `MouseInput`), or read the key mappings (`options.keyAttack.isDown()`).
- `MouseButtonInfo` got `isLeftMouse()`, `isMiddleMouse()`, `isRightMouse()`, `isMouse4()` and `isMouse5()` (SDL button numbers 1 to 5).
- `MouseHandler#onDrop(handle, paths)` is now `onDrop(paths)`, and `SDLEventHandler#handleDropCompleteEvent()` has no parameter anymore.
- New `InputType.KEYBOARD_SELECTION`. While the last input type is a keyboard one, `MouseHandler#onInputTypeChanged` hides the cursor
  through SDL. Moving the mouse more than 7 GUI pixels in a screen, clicking or scrolling switches back to `MOUSE`.
- `KeyboardHandler` only switches to `KEYBOARD_ARROW` or `KEYBOARD_SELECTION` (arrow keys, Space, Enter) while `Screen#isInputCaptured()`
  is false. Tab always switches to `KEYBOARD_TAB`. A screen that sends key presses to its own text input instead of an `EditBox` (like a Rinku
  browser) should return `true` there while that input has focus, or the cursor disappears while the user types. That also keeps the
  Friends key mapping (`O`) from triggering while the user types, which `Minecraft#handleGlobalKeyPress` already checked in 26.3.
- Code that shows its own SDL cursor (`SDL_SetCursor` and `SDL_ShowCursor`) must not show it while `minecraft.getLastInputType().isKeyboard()`.
  `MouseHandler` keeps track of the hidden cursor itself and only shows it again when the input type switches back to `MOUSE`, so a cursor
  shown in between stays visible while Minecraft thinks it's hidden. Set the shape anyway, so it's right once Minecraft shows the cursor
  (see Rinku's `BrowserCursorController`).
- `Options.keySocialInteractions` is now `keyOtherPlayers`. New: `keyRepeatRecipeOrTrade`.

## Window

- Minecraft creates the game window **hidden** now (`SDL_WINDOW_HIDDEN` is in the creation flags, 8232 instead of 8224) and shows it
  in the new `Window#show()`, which `Minecraft#showWindow()` calls in the `Minecraft` constructor.
- NeoForge also shows the window earlier, in `EarlyWindowHandoff#completeWindowHandoff` (two `SDL_ShowWindow` calls), and `Window#show()`
  still runs afterwards.
- Off-screen test clients: adding `SDL_WINDOW_HIDDEN` in `Window#createWindow` does nothing anymore. Skip `SDL_ShowWindow` in `Window#show()`
  instead (and in `completeWindowHandoff` on NeoForge). See `MixinWindow` and `MixinEarlyWindowHandoff` in Konkrete, Melody or Rinku.
- Test clients with Rinku: Chromium plays its audio on its own, so the master volume doesn't mute browsers. They only stay silent in Rinku's
  own off-screen mode (`RINKU_TEST_OFFSCREEN=true`), which passes `--mute-audio` to Chromium.
- `Window` has only one constructor left (the one with `maximumSize`). New: `isWayland()`, `show()`.

## Sound

Code that only plays its own audio through OpenAL (like Melody) ports without changes. These stayed the same:

- `SoundEngine`: the `loaded` and `options` fields, `reload()`, `refreshCategoryVolume(SoundSource)` and `updateCategoryVolume(SoundSource, float)`.
  The volume sliders still call `SoundManager#refreshCategoryVolume`, which calls the one in `SoundEngine`.
- `SoundManager`: the `soundEngine` field, `reload()`, `refreshCategoryVolume(...)` and `updateCategoryVolume(...)`.
- `Options#getSoundSourceVolume`, `#getFinalSoundSourceVolume` and `#getSoundSourceOptionInstance`, `Library#init(String, DeviceList, boolean)`,
  `JOrbisAudioStream` and `SoundSource`.

Sound instances and sound events changed:

| 26.3 | 26.4 |
| --- | --- |
| `SoundInstance#getOrResolve(soundManager)` (returns the `WeighedSoundEvents` or `null`) | `resolveAndSelectSound(soundManager)` (returns `false` for unknown or empty sounds) |
| `SoundInstance#getSound()` / `getSoundEvent()` return `null` before resolving | Not nullable anymore. `AbstractSoundInstance` throws ("Not resolved") before `resolveAndSelectSound` |
| `SoundEventListener#onPlaySound(sound, soundEvent, range)` | `onPlaySound(sound, soundEvent, range, soundEngineLoaded)` |
| `SimpleSoundInstance.forUI(sound, pitch)` / `forUI(SoundEvent, pitch, volume)` | `forUI(Holder<SoundEvent>)` / `forUI(Holder<SoundEvent>, pitch, volume)`. New: `forPreview(sound, source, volume)` |
| `new WeighedSoundEvents(location, subtitleKey)` | `new WeighedSoundEvents(@Nullable Component subtitle)` |
| `SoundManager#getChannelDebugString()` | `fillChannelDebug(DebugFact)` (`SoundEngine` and `Library` take a `DebugFact` too) |

- `SoundEngine#play` now resolves the sound and notifies its `SoundEventListener`s (subtitles) also while the engine isn't loaded,
  before it returns `NOT_STARTED`. `SubtitleOverlay` ignores `soundEngineLoaded`.
- `MusicManager.currentMusic` is `null` when the music didn't start, instead of an instance with an empty sound.
- Gone: `SoundManager.EMPTY_SOUND`, `EMPTY_SOUND_LOCATION` and the `INTENTIONALLY_EMPTY_SOUND...` constants, `SoundEngine.MISSING_SOUND`
  and `SoundEvents.EMPTY`. `WeighedSoundEvents#getSound` and `Weighted#getSound` return `null` instead of an empty sound.
- Constants registered with `register(...)` (like `SoundEvents.VILLAGER_NO`) are still plain `SoundEvent`s, so `forUI` needs
  `Holder.direct(sound)` for them.
- `SoundEvents` has about 460 constants less. The block sounds are grouped per block sound set now: `SoundEvents.GRASS_BREAK` and
  `GRASS_PLACE` are `SoundEvents.GRASS.breakSound()` and `.placeSound()`. These are `BlockSoundCollection<Optional<Holder<SoundEvent>>>`
  records with `breakSound`, `stepSound`, `placeSound`, `hitSound` and `fallSound`. The `Holder.Reference<SoundEvent>` constants
  (like `UI_BUTTON_CLICK`) are typed `Holder<SoundEvent>` now.
- Good to know for OpenAL code (checked in game on 26.4): `SoundEngine#reload()` creates a new OpenAL context, which hands out source IDs
  from 1 again. Sources you created before are gone, but their old IDs can belong to new sources, so `alIsSource(oldId)` can be `true`
  again. Forget stale sources instead of deleting them, or you might delete someone else's new source.

## Other moves and removals

- `Mth.clamp(...)` is gone. Use Java's `Math.clamp(...)`. **Careful:** `Math.clamp` throws an `IllegalArgumentException` when `min > max`,
  `Mth.clamp` didn't, and `Math.clamp(long, int, int)` returns an `int`.
- `SharedConstants.IS_RUNNING_IN_IDE` is now `net.minecraft.util.DevUtil.IS_RUNNING_IN_IDE`.
- `FormattedText#visit(consumer)` and `visit(consumer, style)` are `visitUnbounded(...)` now. The new `visit(consumer, terminator[, style])`
  and `visitWithoutResult(...)` stop after 65536 parts. `FormattedText#getString()` is gone (only `getString(int limit)` is left there;
  `Component#getString()` stays), and so is `Component#toFlatList()`.
- `ServerAddress(host, port)` is `ServerAddress(host, port, QueryProperties)` now (`net.minecraft.network.QueryProperties.EMPTY` for none).
  `ServerAddress.parseString` also reads `user@host:port?key=value` addresses.
- `ProblemReporter.Collector#isEmpty()` is `hasAnyProblems()` now (inverted), and `hasFatalProblems()` is `hasErrors()`.
- `StructureStart.INVALID_START` is gone; `getStructureWithPieceAt` returns `null` instead.
- `ClientboundTakeItemEntityPacket` is a record now (`playerId()` and so on).
- `CommandSourceStack#registryAccess()` is gone (it came from `SharedSuggestionProvider`). Use `source.getServer().registryAccess()`.
- **Server commands get turned into the client's suggestion tree** (`SuggestionBox.fromFullTree`) when the command list gets built, so
  every node of a mod command must be convertible, or **loading a world throws** (`UnsupportedOperationException`, on Fabric already in
  `requires(...)` through Fabric API):
  - Requirements: only `Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)` (a `PermissionProviderCheck`) or the default
    one. A lambda like `requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))` fails.
  - Argument types: only `SerializableArgument`s. Brigadier's own types fail, use `net.minecraft.commands.arguments.StringArgument.string()`/
    `word()`/`greedyString()`, `BooleanArgument.bool()`, `IntegerArgument.integer(...)` and their `getString`/`getBool`/`getInteger`.
  - Custom suggestions: only `CustomSuggestion`s. Fixed values: `SuggestLiteralString.suggestLiteral(...)` (suggested on the client).
    Values only the server knows: `SuggestionProviders.serverOnly((server, context, builder) -> ...)`, where `context.getSource()` is a
    `SuggestionContext` and `entity()` the player that asked (a `ServerPlayerSuggestionContext`).
- `options.txt` files of older versions get `preferredGraphicsBackend` reset to `default` by `OptionsForceDefaultGraphicsApiFix` when
  they get upgraded, so set the backend again after the first start of an old game directory.
- Client command suggestions: `ClientSuggestionProvider` and `ClientPacketListener#getCommands()` are gone. `connection.commandSuggestions()`
  returns a `SuggestionBox`, whose `parse(reader, connection.getSuggestionsProvider())` gives a `SuggestionBox.Result` with
  `computeSuggestions(cursor)`, `parseResults()` and `hasMessageArguments()`. `getCustomTabSuggestions()` is `customTabSuggestions()`,
  and `SharedSuggestionProvider.suggest(...)` is `net.minecraft.commands.suggestions.SuggestionContext.suggest(...)`.
  `CommandSuggestions.currentParse` is a `SuggestionBox.Result` now.
- `SoundType` is gone. Blocks use `BlockSoundSet` and the constants in `BlockSoundSets` (`net.minecraft.world.level.block.sounds`),
  for example `.sound(BlockSoundSets.STONE)`.
- `Crypt` and `CryptException` are gone. The crypto code is in `net.minecraft.util.crypto` now.
- `SharedSuggestionProvider` and the `net.minecraft.commands.synchronization` package are gone. Command suggestions are in
  `net.minecraft.commands.suggestions` now (`SuggestionProviders`, `CustomSuggestion`, ...).
- `net.minecraft.core.dispenser` got reorganized (12 classes removed, 27 added).
- `NativeImage#writeToGpuTexture(CommandEncoder, GpuTexture)` uploads an image into an existing texture.

## NeoForge

- The GUI layer API got renamed after the HUD:
  `RenderGuiEvent` → `RenderHudEvent`, `RenderGuiLayerEvent` → `RenderHudLayerEvent`, `RegisterGuiLayersEvent` → `RegisterHudLayersEvent`,
  `CustomizeGuiOverlayEvent` → `CustomizeHudOverlayEvent`, `GuiLayer` / `GuiLayerManager` / `VanillaGuiLayers` → `HudLayer` / `HudLayerManager` / `VanillaHudLayers`.
  Apart from the names, they have the same members, and `VanillaHudLayers` has the same layer IDs as `VanillaGuiLayers`.
- The HUD events have no `getPartialTick()` anymore (it returned the `DeltaTracker`). Use `event.getGuiGraphics().deltaTracker()`.
- Gone: `RegisterMenuScreensEvent`, `RegisterParticleProvidersEvent`, `RegisterSpriteSourcesEvent`, `RegisterItemModelsEvent` and other
  client registration events, `PipelineModifiers`/`RegisterPipelineModifiersEvent`, the `client.stencil` package, `FluidType`,
  `DeferredSoundType` and `DataPackRegistryEvent`. New: client registries (`net.neoforged.neoforge.client.registries`),
  `RenderPipelineManager`, `NewDatapackRegistryEvent`, `ExtendedFluidProperties`, `ButtonBuilderExtension` and many other `...Extension` interfaces.
  Check the 26.4 NeoForge jar for the replacement of anything you used.
- `NeoForgeCommonConfig` and `NeoForgeServerConfig` are gone. There are `NeoForgeLocalConfig` and `NeoForgeSyncedConfig` now.
- The screen hook is `ClientHooks.extractScreen(Screen, Stack<Screen>, GuiGraphicsExtractor)`.
- NeoForge adds a `GuiGraphicsExtractor#tooltip(..., ItemStack)` overload, which its deferred tooltips call. Select tooltip methods
  with full descriptors in mixins.
- FML 13 loads jars without `module-info` as automatic modules, which open all their packages.

## Sodium and Iris

- Sodium `mc26.4-0.9.4` and Iris `1.12.4+26.4` are out. Their sources are in `.MINECRAFT_SOURCES/26.4/libraries`.
  For the Fabric dev runtime: `maven.modrinth:sodium:mc26.4-0.9.4-fabric` and `maven.modrinth:iris:1.12.4+26.4-fabric`.
- Neither mixes into `Gui`, `MouseHandler`, `KeyMapping`, `Window`, `InputConstants` or NeoForge's `EarlyWindowHandoff`.
  Both inject into `Minecraft#<init>` and `RenderSystem`, at other points than Konkrete and Melody.
  Window creation is hooked in `GlBackend#createWindow` instead (both inject at `SDL_CreateWindow`, and Sodium also redirects it).
- Neither touches the sound engine (`SoundEngine`, `SoundManager`, `Library`, OpenAL). The only sound class Iris mixes into is
  `BiomeAmbientSoundsHandler` (and it reads it from `LocalPlayer`).
- New in Iris 1.12: it injects at the head of `Minecraft#close`, but only closes its own render backend and pipelines there, not Minecraft's
  `GpuDevice`. Mods that free their GPU resources at the same point (like Rinku) work in either order.
- Iris injects at the return of `TextureManager#reload` (PBR textures) and `#dumpTextures`. Textures registered through an `ExternalTextureProvider`
  keep working across reloads with Iris (checked in game with Rinku).
