package de.keksuccino.fancymenu.customization.layer;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import com.google.common.collect.Lists;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.fancymenu.customization.action.blocks.AbstractExecutableBlock;
import de.keksuccino.fancymenu.customization.background.MenuBackground;
import de.keksuccino.fancymenu.customization.decorationoverlay.AbstractDecorationOverlay;
import de.keksuccino.fancymenu.customization.decorationoverlay.DecorationOverlayPass;
import de.keksuccino.fancymenu.customization.element.elements.button.custombutton.ButtonElement;
import de.keksuccino.fancymenu.customization.requirement.internal.RequirementContainer;
import de.keksuccino.fancymenu.customization.screen.identifier.ScreenIdentifierHandler;
import de.keksuccino.fancymenu.events.widget.RenderedGuiListHeaderFooterEvent;
import de.keksuccino.fancymenu.customization.element.elements.button.vanillawidget.VanillaWidgetElement;
import de.keksuccino.fancymenu.customization.layout.Layout;
import de.keksuccino.fancymenu.customization.layout.LayoutBase;
import de.keksuccino.fancymenu.customization.widget.ScreenWidgetDiscoverer;
import de.keksuccino.fancymenu.events.widget.RenderTabNavigationBarHeaderBackgroundEvent;
import de.keksuccino.fancymenu.util.ScreenUtils;
import de.keksuccino.fancymenu.util.event.acara.EventHandler;
import de.keksuccino.fancymenu.util.event.acara.EventPriority;
import de.keksuccino.fancymenu.util.event.acara.EventListener;
import de.keksuccino.fancymenu.events.screen.*;
import de.keksuccino.fancymenu.customization.widget.WidgetMeta;
import de.keksuccino.fancymenu.customization.ScreenCustomization;
import de.keksuccino.fancymenu.customization.layout.LayoutHandler;
import de.keksuccino.fancymenu.events.ModReloadEvent;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementSpaceInputListener;
import de.keksuccino.fancymenu.customization.placeholder.PlaceholderParser;
import de.keksuccino.fancymenu.customization.widget.identification.WidgetIdentifierHandler;
import de.keksuccino.fancymenu.mixin.mixins.common.client.IMixinAbstractSelectionList;
import de.keksuccino.fancymenu.mixin.mixins.common.client.IMixinScreen;
import de.keksuccino.fancymenu.util.ScreenTitleUtils;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.GuiBlurRenderer;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.rendering.ui.screen.CustomizableScreen;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.audio.IAudio;
import de.keksuccino.fancymenu.util.resource.resources.texture.ITexture;
import de.keksuccino.konkrete.math.MathUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@SuppressWarnings({"unused", "deprecation"})
public class ScreenCustomizationLayer implements ElementFactory {

	private static final Logger LOGGER = LogManager.getLogger();
	private final ScreenAudioPlaybackController audioPlaybackController = new ScreenAudioPlaybackController();

	private static final int BACKGROUND_OVERLAY_COLOR_FANCYMENU = 0x40000000;
	private static final int VANILLA_BACKGROUND_BLUR_RADIUS_FANCYMENU = 5;

	protected String screenIdentifier;
	public LayoutBase layoutBase = new LayoutBase();
	@NotNull
	public List<AbstractElement> allElements = new ArrayList<>();
	public Layout.OrderedElementCollection normalElements = new Layout.OrderedElementCollection();
	public List<VanillaWidgetElement> vanillaWidgetElements = new ArrayList<>();
	public Map<String, RandomLayoutContainer> randomLayoutGroups = new HashMap<>();
	public List<Layout> activeLayouts = new ArrayList<>();
	public List<String> delayAppearanceFirstTime = new ArrayList<>();
	public List<ScreenCustomizationLayer.ThreadCaller> delayThreads = new ArrayList<>();
	public boolean backgroundDrawable;
	private boolean backgroundRenderedThisFrame = false;
	public boolean forceDisableCustomMenuTitle = false;
	public float backgroundOpacity = 1.0F;
	public Map<RequirementContainer, Boolean> cachedLayoutWideLoadingRequirements = new HashMap<>();
	@NotNull
	public List<WidgetMeta> cachedScreenWidgetMetas = new ArrayList<>();
	/** The first {@link TabNavigationBar} of the target {@link Screen}, if it has one. This is NULL if the {@link Screen} has no {@link TabNavigationBar}. **/
	@Nullable
	public TabNavigationBar cachedTabNavigationBar = null;
	public boolean loadEarly = false;
	private boolean buildingElements = false;

	public static Map<Class<?>, Component> cachedOriginalMenuTitles = new HashMap<>();

	public ScreenCustomizationLayer(@NotNull String screenIdentifier) {
		Objects.requireNonNull(screenIdentifier);
		this.screenIdentifier = screenIdentifier;
		EventHandler.INSTANCE.registerListenersOf(this);
	}

	@NotNull
	public String getScreenIdentifier() {
		return this.screenIdentifier;
	}

	public void resetLayer() {
		this.audioPlaybackController.cancel();
		this.delayAppearanceFirstTime.clear();
		for (RandomLayoutContainer c : this.randomLayoutGroups.values()) {
			c.reset(true);
		}
	}

	@EventListener
	public void onModReload(ModReloadEvent e) {
		RandomLayoutContainer.CACHED_PICKS.clear();
		this.resetLayer();
	}

	@EventListener
	public void onOpenScreen(OpenScreenEvent e) {

		if (!this.isLayerForScreen(e.getScreen())) return;
		this.audioPlaybackController.cancel();
		if (!this.shouldCustomize(e.getScreen())) return;

		//Cache original menu title
		if (!cachedOriginalMenuTitles.containsKey(e.getScreen().getClass())) {
			cachedOriginalMenuTitles.put(e.getScreen().getClass(), e.getScreen().getTitle());
		}

	}

	@EventListener
	public void onOpenScreenPostInit(OpenScreenPostInitEvent e) {

		if (!this.shouldCustomize(e.getScreen())) return;

		this.allElements.forEach(AbstractElement::_onOpenScreen);

		this.layoutBase.menuBackgrounds.forEach(MenuBackground::onOpenScreen);

		this.layoutBase.openScreenExecutableBlocks.forEach(AbstractExecutableBlock::execute);

	}

	@EventListener
	public void onCloseScreen(CloseScreenEvent e) {

		if (!this.isLayerForScreen(e.getClosedScreen())) return;
		this.audioPlaybackController.cancel();
		if (!this.shouldCustomize(e.getClosedScreen())) return;

		this.allElements.forEach(element -> {
			element.onCloseScreen(e.getClosedScreen(), e.getNewScreen());
			element.onCloseScreen();
			element.onDestroyElement();
		});

		this.layoutBase.menuBackgrounds.forEach(menuBackground -> menuBackground.onCloseScreen(e.getClosedScreen(), e.getNewScreen()));
		this.layoutBase.menuBackgrounds.forEach(MenuBackground::onCloseScreen);
		this.layoutBase.decorationOverlays.forEach(pair -> pair.getSecond().onCloseScreen(e.getClosedScreen(), e.getNewScreen()));
		LayoutHandler.releaseRetiredLayoutsNotIn(List.of());

		IMixinScreen closedScreenMixin = (IMixinScreen)e.getClosedScreen();
		this.layoutBase.menuBackgrounds.forEach(menuBackground -> {
			closedScreenMixin.getChildrenFancyMenu().remove(menuBackground);
			closedScreenMixin.getRenderablesFancyMenu().remove(menuBackground);
			closedScreenMixin.getNarratablesFancyMenu().remove(menuBackground);
		});
		this.layoutBase.decorationOverlays.forEach(pair -> {
			closedScreenMixin.getChildrenFancyMenu().remove(pair.getSecond());
			closedScreenMixin.getRenderablesFancyMenu().remove(pair.getSecond());
			closedScreenMixin.getNarratablesFancyMenu().remove(pair.getSecond());
		});

		if (this.layoutBase.closeAudio != null) {
			ResourceSupplier<IAudio> closeAudioSupplier = this.layoutBase.closeAudio;
			// A close cue must survive the screen removal that triggers it. Its bounded controller still cancels it when the
			// exact layout retires, a newer cue supersedes it, loading terminates, or the client shuts down.
			this.audioPlaybackController.playWhenReady(ScreenAudioPlaybackController.Cue.CLOSE, closeAudioSupplier, this.layoutBase.closeAudioSoundChannel, this.layoutBase.closeAudioVolume, this.findAudioOwner(closeAudioSupplier, false));
		}

		this.layoutBase.closeScreenExecutableBlocks.forEach(AbstractExecutableBlock::execute);

	}

	@EventListener
	public void onInitOrResizeScreenPre(InitOrResizeScreenEvent.Pre e) {

		this.cachedTabNavigationBar = null;

		for (ThreadCaller t : this.delayThreads) {
			t.running.set(false);
		}
		this.delayThreads.clear();

		if (!this.shouldCustomize(e.getScreen())) {
			if (this.isLayerForScreen(e.getScreen())) this.audioPlaybackController.cancel();
			return;
		}

		// The same layer instance is rebuilt in place. Clear template results before removing its old element graph so a
		// layout that no longer contains any buttons cannot briefly reuse an old template until the normal cache expiry.
		ButtonElement.resetTemplateCache(this);

		this.allElements.forEach(element -> {
			//Call onResizeScreen() for all OLD elements BEFORE resizing the screen
			if (e.getInitializationPhase() == InitOrResizeScreenEvent.InitializationPhase.RESIZE) {
				element.onBeforeResizeScreen();
			}
			//Call onDestroyElement() for all OLD elements before resizing the screen, because they get rebuild on resize
			element.onDestroyElement();
		});

		if (e.getInitializationPhase() == InitOrResizeScreenEvent.InitializationPhase.RESIZE) {
		this.layoutBase.menuBackgrounds.forEach(MenuBackground::onBeforeResizeScreen);
		}

		List<MenuBackground> oldMenuBackgrounds = new ArrayList<>(this.layoutBase.menuBackgrounds);

		List<Layout> rawLayouts = LayoutHandler.getEnabledLayoutsForScreenIdentifier(this.getScreenIdentifier(), true);
		List<Layout> normalLayouts = new ArrayList<>();

		this.activeLayouts.clear();
		this.layoutBase = new LayoutBase();
		this.normalElements = new Layout.OrderedElementCollection();
		this.vanillaWidgetElements.clear();
		this.allElements.clear();
		this.backgroundOpacity = 1.0F;
		this.backgroundDrawable = false;
		this.cachedLayoutWideLoadingRequirements.clear();

		for (RandomLayoutContainer c : this.randomLayoutGroups.values()) {
			c.clearLayouts();
		}

		for (Layout layout : rawLayouts) {

			RequirementContainer layoutWideRequirementContainer = layout.layoutWideRequirementContainer;
			this.cachedLayoutWideLoadingRequirements.put(layoutWideRequirementContainer, layoutWideRequirementContainer.requirementsMet());
			if (!layoutWideRequirementContainer.requirementsMet()) {
				continue;
			}

			if (layout.randomMode) {
				String group = layout.randomGroup;
				if (!this.randomLayoutGroups.containsKey(group)) {
					this.randomLayoutGroups.put(group, new RandomLayoutContainer(group, this));
				}
				RandomLayoutContainer randomContainer = this.randomLayoutGroups.get(group);
				if (randomContainer != null) {
					randomContainer.addLayout(layout);
				}
			} else {
				normalLayouts.add(layout);
			}

		}

		List<String> trashLayoutGroups = new ArrayList<>();
		for (Map.Entry<String, RandomLayoutContainer> m : this.randomLayoutGroups.entrySet()) {
			if (m.getValue().getLayouts().isEmpty()) {
				trashLayoutGroups.add(m.getKey());
			}
		}
		for (String s : trashLayoutGroups) {
			this.randomLayoutGroups.remove(s);
		}

		this.activeLayouts = new ArrayList<>(normalLayouts);
		this.randomLayoutGroups.values().forEach((container) -> this.activeLayouts.add(container.getRandomLayout()));

		//Sort layouts by its index, so the layout with the smallest index is first in the list
		this.activeLayouts.sort(Comparator.comparingInt(l -> l.layoutIndex));

		//Stack active layouts
		this.layoutBase = LayoutBase.stackLayoutBases(this.activeLayouts.toArray(new LayoutBase[]{}));
		ResourceSupplier<IAudio> openAudioSupplier = this.layoutBase.openAudio;
		ResourceSupplier<IAudio> closeAudioSupplier = this.layoutBase.closeAudio;
		this.audioPlaybackController.retainConfigured(openAudioSupplier, this.findAudioOwner(openAudioSupplier, true), closeAudioSupplier, this.findAudioOwner(closeAudioSupplier, false));

		Window window = Minecraft.getInstance().getWindow();

		//Handle forced GUI scale
		if (this.layoutBase.forcedScale != 0) {
			float newscale = this.layoutBase.forcedScale;
			if (newscale <= 0) {
				newscale = 1;
			}
			window.setGuiScale(newscale);
			e.getScreen().width = window.getGuiScaledWidth();
			e.getScreen().height = window.getGuiScaledHeight();
		}

		//Handle auto-scaling
		if ((this.layoutBase.autoScalingWidth != 0) && (this.layoutBase.autoScalingHeight != 0) && (this.layoutBase.forcedScale != 0)) {
			double guiWidth = e.getScreen().width * window.getGuiScale();
			double guiHeight = e.getScreen().height * window.getGuiScale();
			double percentX = (guiWidth / (double)this.layoutBase.autoScalingWidth) * 100.0D;
			double percentY = (guiHeight / (double)this.layoutBase.autoScalingHeight) * 100.0D;
			double newScaleX = (percentX / 100.0D) * window.getGuiScale();
			double newScaleY = (percentY / 100.0D) * window.getGuiScale();
			double newScale = Math.min(newScaleX, newScaleY);
			window.setGuiScale(newScale);
			e.getScreen().width = window.getGuiScaledWidth();
			e.getScreen().height = window.getGuiScaledHeight();
		}

		oldMenuBackgrounds.forEach(menuBackground -> {
			if (!this.layoutBase.menuBackgrounds.contains(menuBackground)) menuBackground.onDisableOrRemove();
		});

		this.layoutBase.menuBackgrounds.forEach(MenuBackground::onAfterEnable);
		LayoutHandler.releaseRetiredLayoutsNotIn(this.activeLayouts);

	}

	@EventListener
	public void onInitOrResizeScreenPost(InitOrResizeScreenEvent.Post e) {

		this.cachedTabNavigationBar = null;

		if (!this.shouldCustomize(e.getScreen())) return;

		for (Renderable renderable : e.getRenderables()) {
			if (renderable instanceof TabNavigationBar bar) {
				this.cachedTabNavigationBar = bar;
				break;
			}
		}

		if (ScreenCustomization.isNewMenu()) {
			this.audioPlaybackController.cancel();
			if (this.layoutBase.openAudio != null) {
				ResourceSupplier<IAudio> openAudioSupplier = this.layoutBase.openAudio;
				this.audioPlaybackController.playWhenReady(ScreenAudioPlaybackController.Cue.OPEN, openAudioSupplier, this.layoutBase.openAudioSoundChannel, this.layoutBase.openAudioVolume, this.findAudioOwner(openAudioSupplier, true));
			}
		}

		this.cachedScreenWidgetMetas = ScreenWidgetDiscoverer.getWidgetsOfScreen(e.getScreen());

		this.constructElementInstances(this.getScreenIdentifier(), this.cachedScreenWidgetMetas, this.activeLayouts, this.normalElements, this.vanillaWidgetElements);
		this.allElements.addAll(this.normalElements.backgroundElements);
		this.allElements.addAll(this.normalElements.foregroundElements);
		this.allElements.addAll(this.vanillaWidgetElements);

		for (AbstractElement ae : this.allElements) {
			//Add widgets of element to screen
			List<GuiEventListener> widgetsToRegister = ae.getWidgetsToRegister();
			if (widgetsToRegister != null) {
				//Element children get always added at pos 0, so reverse the list to preserve the natural widget order
				widgetsToRegister = Lists.reverse(widgetsToRegister);
				for (GuiEventListener w : widgetsToRegister) {
					// Widgets of children take their input through a listener that knows what their container shows of them
					if ((ae.getParentContainer() != null) && !ae.registersChildWidgetsDirectly() && !(w instanceof ElementSpaceInputListener) && (w instanceof NarratableEntry)) {
						w = wrapChildWidget(ae, w);
					}
					if ((w instanceof NarratableEntry) && !((IMixinScreen)e.getScreen()).getChildrenFancyMenu().contains(w)) {
						((IMixinScreen)e.getScreen()).getChildrenFancyMenu().add(0, w);
						if (e.getScreen() instanceof CustomizableScreen c) c.removeOnInitChildrenFancyMenu().add(w);
					}
				}
			}
			//Update widgets before render, so they don't get rendered uncustomized for one tick
			if (ae instanceof ButtonElement v) {
				v.updateWidget();
			}
		}

		//Add all elements to the screen's widget list
		for (AbstractElement ae : Lists.reverse(this.allElements)) {
			((IMixinScreen)e.getScreen()).getChildrenFancyMenu().add(0, ae);
			if (e.getScreen() instanceof CustomizableScreen c) c.removeOnInitChildrenFancyMenu().add(ae);
		}

		//Add menu background to screen's widget list
		this.layoutBase.menuBackgrounds.forEach(menuBackground -> {
			// Keep backgrounds at the end so normal screen widgets can consume input first.
			((IMixinScreen)e.getScreen()).getChildrenFancyMenu().add(menuBackground);
			if (e.getScreen() instanceof CustomizableScreen c) c.removeOnInitChildrenFancyMenu().add(menuBackground);
		});

		if (e.getInitializationPhase() == InitOrResizeScreenEvent.InitializationPhase.RESIZE) {
			this.layoutBase.menuBackgrounds.forEach(MenuBackground::onAfterResizeScreen);
		}

        this.layoutBase.decorationOverlays.forEach(pair -> {
            pair.getSecond().onScreenInitializedOrResized(e.getScreen(), this.allElements);
            ((IMixinScreen)e.getScreen()).getChildrenFancyMenu().add(0, pair.getSecond());
        });

	}

	@EventListener
	public void onScreenTickPre(ScreenTickEvent.Post e) {

		if (!this.shouldCustomize(e.getScreen())) return;

		this.layoutBase.menuBackgrounds.forEach(MenuBackground::tick);

		for (AbstractElement element : this.allElements) {
			element.tick();
		}

		this.layoutBase.decorationOverlays.forEach(pair -> pair.getSecond().tick(e.getScreen(), this.allElements));

	}

	@EventListener(priority = EventPriority.VERY_HIGH)
	public void onRenderPre(RenderScreenEvent.Pre e) {

		if (!this.shouldCustomize(e.getScreen())) return;

		this.backgroundRenderedThisFrame = false;

		//Re-init screen if layout-wide loading requirements changed
		for (Map.Entry<RequirementContainer, Boolean> m : this.cachedLayoutWideLoadingRequirements.entrySet()) {
			if (m.getKey().requirementsMet() != m.getValue()) {
				ScreenCustomization.reInitCurrentScreen();
				break;
			}
		}

		//Set custom menu title
		if ((this.layoutBase.customMenuTitle != null) && !this.forceDisableCustomMenuTitle) {
			ScreenTitleUtils.setScreenTitle(e.getScreen(), Component.literal(PlaceholderParser.replacePlaceholders(this.layoutBase.customMenuTitle)));
		}

		//Render vanilla button elements (render in pre, because Vanilla Widget elements don't actually render the widget, they just manage it, so it's important to call their render logic before everything else)
		for (AbstractElement element : new ArrayList<>(this.vanillaWidgetElements)) {
			element.renderInternal(e.getGraphics(), e.getMouseX(), e.getMouseY(), e.getPartial());
		}

	}

	@EventListener
	public void onRenderPost(RenderScreenEvent.Post e) {

		if (!this.shouldCustomize(e.getScreen())) return;

		//Render background elements in foreground if it wasn't possible to render to the menu background
		if (!this.backgroundDrawable) {
			// The background pass of decoration overlays has to come before any element, so it moves here too
			AbstractDecorationOverlay._renderPassOfAll(this.layoutBase.decorationOverlays, DecorationOverlayPass.BACKGROUND, e.getGraphics(), e.getMouseX(), e.getMouseY(), e.getPartial());
			for (AbstractElement element : new ArrayList<>(this.normalElements.backgroundElements)) {
				renderIfNotInContainer(element, e.getGraphics(), e.getMouseX(), e.getMouseY(), e.getPartial());
			}
		}
		//Render foreground elements
		for (AbstractElement element : new ArrayList<>(this.normalElements.foregroundElements)) {
			renderIfNotInContainer(element, e.getGraphics(), e.getMouseX(), e.getMouseY(), e.getPartial());
		}

		AbstractDecorationOverlay._renderPassOfAll(this.layoutBase.decorationOverlays, DecorationOverlayPass.FOREGROUND, e.getGraphics(), e.getMouseX(), e.getMouseY(), e.getPartial());

	}

	@EventListener
	public void drawToBackground(RenderedScreenBackgroundEvent e) {
		this.renderBackground(e.getGraphics(), e.getMouseX(), e.getMouseY(), e.getPartial(), e.getScreen());
	}

	@EventListener
	public void onRenderListHeaderFooterPre(RenderedGuiListHeaderFooterEvent e) {

		GuiGraphics graphics = e.getGraphics();

		if (this.shouldCustomize(Minecraft.getInstance().screen)) {

			AbstractSelectionList<?> list = e.getList();
			IMixinAbstractSelectionList listAccessor = (IMixinAbstractSelectionList) list;
			int listX = listAccessor.getX0FancyMenu();
			int listY = listAccessor.getY0FancyMenu();
			int listRight = listAccessor.getX1FancyMenu();
			int listBottom = listAccessor.getY1FancyMenu();
			int listWidth = listAccessor.getWidthFancyMenu();

			ITexture headerTexture = (this.layoutBase.scrollListHeaderTexture != null) ? this.layoutBase.scrollListHeaderTexture.get() : null;
			ITexture footerTexture = (this.layoutBase.scrollListFooterTexture != null) ? this.layoutBase.scrollListFooterTexture.get() : null;

			boolean canRenderCustom = (headerTexture != null) || (footerTexture != null) || !this.layoutBase.renderScrollListHeaderShadow || !this.layoutBase.renderScrollListFooterShadow;
			if (!canRenderCustom) return;

			if (headerTexture != null) {
				ResourceLocation loc = headerTexture.getResourceLocation();
				if (loc != null) {
					RenderingUtils.resetShaderColor(graphics);
					if (this.layoutBase.preserveScrollListHeaderFooterAspectRatio) {
						int[] headerSize = headerTexture.getAspectRatio().getAspectRatioSizeByMinimumSize(listWidth, listY);
						int headerWidth = headerSize[0];
						int headerHeight = headerSize[1];
						int headerX = listX + (listWidth / 2) - (headerWidth / 2);
						int headerY = (listY / 2) - (headerHeight / 2);
						graphics.enableScissor(listX, 0, listRight, listY);
						RenderingUtils.setupAlphaBlend();
						graphics.blit(loc, headerX, headerY, 0.0F, 0.0F, headerWidth, headerHeight, headerWidth, headerHeight);
						graphics.disableScissor();
					} else if (this.layoutBase.repeatScrollListHeaderTexture) {
						RenderingUtils.blitRepeat(graphics, loc, listX, 0, listWidth, listY, headerTexture.getWidth(), headerTexture.getHeight());
					} else {
						RenderingUtils.setupAlphaBlend();
						graphics.blit(loc, listX, 0, 0.0F, 0.0F, listWidth, listY, listWidth, listY);
					}
				}
			}

			if (footerTexture != null) {
				ResourceLocation loc = footerTexture.getResourceLocation();
				if (loc != null) {
					RenderingUtils.resetShaderColor(graphics);
					if (this.layoutBase.preserveScrollListHeaderFooterAspectRatio) {
						int footerOriginalHeight = ScreenUtils.getScreenHeight() - listBottom;
						if (footerOriginalHeight <= 0) footerOriginalHeight = 1;
						int[] footerSize = footerTexture.getAspectRatio().getAspectRatioSizeByMinimumSize(listWidth, footerOriginalHeight);
						int footerWidth = footerSize[0];
						int footerHeight = footerSize[1];
						int footerX = listX + (listWidth / 2) - (footerWidth / 2);
						int footerY = listBottom + (footerOriginalHeight / 2) - (footerHeight / 2);
						graphics.enableScissor(listX, listBottom, listRight, listBottom + footerOriginalHeight);
						RenderingUtils.setupAlphaBlend();
						graphics.blit(loc, footerX, footerY, 0.0F, 0.0F, footerWidth, footerHeight, footerWidth, footerHeight);
						graphics.disableScissor();
					} else if (this.layoutBase.repeatScrollListFooterTexture) {
						int footerHeight = ScreenUtils.getScreenHeight() - listBottom;
						if (footerHeight <= 0) footerHeight = 1;
						RenderingUtils.blitRepeat(graphics, loc, listX, listBottom, listWidth, footerHeight, footerTexture.getWidth(), footerTexture.getHeight());
					} else {
						int footerHeight = ScreenUtils.getScreenHeight() - listBottom;
						if (footerHeight <= 0) footerHeight = 1;
						RenderingUtils.setupAlphaBlend();
						graphics.blit(loc, listX, listBottom, 0.0F, 0.0F, listWidth, footerHeight, listWidth, footerHeight);
					}
				}
			}

		}

	}

	@EventListener
	public void onRenderTabNavigationBarHeaderBackgroundPre(RenderTabNavigationBarHeaderBackgroundEvent.Pre e) {

		GuiGraphics graphics = e.getGraphics();

		if (this.shouldCustomize(Minecraft.getInstance().screen)) {

			ITexture headerTexture = (this.layoutBase.scrollListHeaderTexture != null) ? this.layoutBase.scrollListHeaderTexture.get() : null;

			if (headerTexture != null) {
				ResourceLocation loc = headerTexture.getResourceLocation();
				if (loc != null) {
					e.setCanceled(true);
					RenderingUtils.resetShaderColor(graphics);
					if (this.layoutBase.preserveScrollListHeaderFooterAspectRatio) {
						int[] headerSize = headerTexture.getAspectRatio().getAspectRatioSizeByMinimumSize(e.getHeaderWidth(), e.getHeaderHeight());
						int headerWidth = headerSize[0];
						int headerHeight = headerSize[1];
						int headerX = (e.getHeaderWidth() / 2) - (headerWidth / 2);
						int headerY = (e.getHeaderHeight() / 2) - (headerHeight / 2);
						graphics.enableScissor(0, 0, e.getHeaderWidth(), e.getHeaderHeight());
						RenderingUtils.setupAlphaBlend();
						graphics.blit(loc, headerX, headerY, 0.0F, 0.0F, headerWidth, headerHeight, headerWidth, headerHeight);
						graphics.disableScissor();
					} else if (this.layoutBase.repeatScrollListHeaderTexture) {
						RenderingUtils.blitRepeat(graphics, loc, 0, 0, e.getHeaderWidth(), e.getHeaderHeight(), headerTexture.getWidth(), headerTexture.getHeight());
					} else {
						RenderingUtils.setupAlphaBlend();
						graphics.blit(loc, 0, 0, 0.0F, 0.0F, e.getHeaderWidth(), e.getHeaderHeight(), e.getHeaderWidth(), e.getHeaderHeight());
					}
					RenderingUtils.resetShaderColor(graphics);
				}
			}

		}

	}

	protected void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial, Screen screen) {

		if (!this.shouldCustomize(screen)) return;
		this.backgroundRenderedThisFrame = true;

	    if (!this.layoutBase.menuBackgrounds.isEmpty()) {
	        boolean show = false;
            for (MenuBackground<?> background : this.layoutBase.menuBackgrounds) {
                if (background.showBackground.tryGetNonNull()) {
                    show = true;
                    break;
                }
            }
            if (show) {
                RenderSystem.enableBlend();
                graphics.fill(0, 0, screen.width, screen.height, DrawableColor.BLACK.getColorIntWithAlpha(this.backgroundOpacity));
            }
        }

		this.layoutBase.menuBackgrounds.forEach(background -> {

			if (background.showBackground.tryGetNonNull()) {

                RenderSystem.enableBlend();

                background.keepBackgroundAspectRatio = this.layoutBase.preserveBackgroundAspectRatio;
                background.opacity = this.backgroundOpacity;
                background._render(graphics, mouseX, mouseY, partial);
                background.opacity = 1.0F;

                //Restore render defaults
                RenderSystem.colorMask(true, true, true, true);
                RenderSystem.depthMask(true);
                RenderSystem.enableCull();
                RenderSystem.enableDepthTest();
                RenderSystem.enableBlend();
                graphics.flush();

            }

		});

		if (this.layoutBase.applyVanillaBackgroundBlur) {
			renderLayoutBackgroundBlur(graphics, screen.width, screen.height, partial);
		}

		if (!this.layoutBase.menuBackgrounds.isEmpty()) {

			if (this.layoutBase.showScreenBackgroundOverlayOnCustomBackground) {
				int overlayY = 0;
				if (this.cachedTabNavigationBar != null) overlayY = this.cachedTabNavigationBar.getRectangle().bottom();
				this._renderBackgroundOverlay(graphics, 0, overlayY, screen.width, screen.height);
			}

		}

		AbstractDecorationOverlay._renderPassOfAll(this.layoutBase.decorationOverlays, DecorationOverlayPass.BACKGROUND, graphics, mouseX, mouseY, partial);

		//Render background elements
		for (AbstractElement elements : new ArrayList<>(this.normalElements.backgroundElements)) {
			renderIfNotInContainer(elements, graphics, mouseX, mouseY, partial);
		}

		this.backgroundDrawable = true;

	}

	/**
	 * Renders the element, unless it is a child of a container. Containers render their children themselves,
	 * at their own place in the order of the elements and cut to what they show of them.
	 */
	protected static void renderIfNotInContainer(@NotNull AbstractElement element, @NotNull GuiGraphics graphics, int mouseX, int mouseY, float partial) {
		if (element.getParentContainer() != null) return;
		element.renderInternal(graphics, mouseX, mouseY, partial);
	}

	@SuppressWarnings("unchecked")
	private static <T extends GuiEventListener & NarratableEntry> GuiEventListener wrapChildWidget(@NotNull AbstractElement element, @NotNull GuiEventListener widget) {
		return ElementSpaceInputListener.ofChildWidget(element, (T) widget);
	}

	public boolean shouldRenderBackgroundFromScrollList() {
		return !this.backgroundRenderedThisFrame && this.hasBackgroundSurfaceCustomizations();
	}

	public boolean shouldReplaceVanillaScrollListBackground() {
		return this.hasVisibleMenuBackground() || !this.normalElements.backgroundElements.isEmpty() || this.layoutBase.applyVanillaBackgroundBlur;
	}

	public boolean shouldReplaceVanillaScreenBackground() {
		if (!this.layoutBase.menuBackgrounds.isEmpty()) {
			return true;
		}
		return (Minecraft.getInstance().level != null) && this.shouldSuppressVanillaInWorldBackgroundOverlay();
	}

	public boolean shouldSuppressVanillaInWorldBackgroundOverlay() {
		return this.hasBackgroundSurfaceCustomizations();
	}

	private boolean hasBackgroundSurfaceCustomizations() {
		return !this.layoutBase.menuBackgrounds.isEmpty() || !this.normalElements.backgroundElements.isEmpty() || this.layoutBase.applyVanillaBackgroundBlur;
	}

	private boolean hasVisibleMenuBackground() {
		for (MenuBackground<?> background : this.layoutBase.menuBackgrounds) {
			if (background.showBackground.tryGetNonNull()) {
				return true;
			}
		}
		return false;
	}

	protected void _renderBackgroundOverlay(GuiGraphics graphics, int x, int y, int width, int height) {
		renderBackgroundOverlay(graphics, x, y, width, height);
	}

	public static void renderBackgroundOverlay(GuiGraphics graphics, int x, int y, int width, int height) {
		RenderingUtils.setupAlphaBlend();
		graphics.fill(x, y, x + width, y + height, BACKGROUND_OVERLAY_COLOR_FANCYMENU);
	}

	public static void renderLayoutBackgroundBlur(GuiGraphics graphics, int width, int height, float partial) {
		if (width <= 0 || height <= 0 || RenderingUtils.isVanillaMenuBlurringBlocked()) {
			return;
		}
		float blurRadius = GuiBlurRenderer.convertFramebufferBlurRadiusToGui(VANILLA_BACKGROUND_BLUR_RADIUS_FANCYMENU);
		GuiBlurRenderer.renderBlurArea(graphics, 0.0F, 0.0F, width, height, blurRadius, 0.0F, DrawableColor.FULLY_TRANSPARENT, partial);
		Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
	}

	@Nullable
	public AbstractElement getElementByInstanceIdentifier(String instanceIdentifier) {
		instanceIdentifier = WidgetIdentifierHandler.normalizeIdentifier(instanceIdentifier);
		for (AbstractElement element : this.allElements) {
			if (element.getInstanceIdentifier().equals(instanceIdentifier)) {
				return element;
			}
		}
		return null;
	}

	/**
	 * Builds the elements like {@link ElementFactory#constructElementInstances(String, List, List, Layout.OrderedElementCollection, List)},
	 * while {@link #isBuildingElements()} returns true. Afterwards, the caches forget the values the elements read while they got built.
	 */
	@Override
	public void constructElementInstances(@Nullable String screenIdentifier, @Nullable List<WidgetMeta> vanillaWidgetMetaList, @NotNull List<Layout> layouts, @NotNull Layout.OrderedElementCollection normalElements, @Nullable List<VanillaWidgetElement> vanillaWidgetElements) {
		boolean wasBuildingElements = this.buildingElements;
		this.buildingElements = true;
		try {
			ElementFactory.super.constructElementInstances(screenIdentifier, vanillaWidgetMetaList, layouts, normalElements, vanillaWidgetElements);
		} finally {
			this.buildingElements = wasBuildingElements;
			ElementFactory.clearValuesCachedWhileBuilding();
		}
	}

	/**
	 * Returns if the layer builds its elements right now. {@link #getElementByInstanceIdentifier(String)} finds none of them
	 * until all of them are built, but some elements read the size and the position of other elements while they get built already.
	 */
	public boolean isBuildingElements() {
		return this.buildingElements;
	}

	@Nullable
	public MenuBackground getMenuBackgroundByInstanceIdentifier(@NotNull String identifier) {
		for (MenuBackground b : this.layoutBase.menuBackgrounds) {
			if (b.getInstanceIdentifier().equals(identifier)) return b;
		}
		return null;
	}

	void cancelPendingAudioPlaybackOwnedBy(@NotNull Collection<Layout> layouts) {
		this.audioPlaybackController.cancelIfOwnedBy(layouts);
	}

	void shutdownAudioPlayback() {
		this.audioPlaybackController.close();
	}

	@Nullable
	private Layout findAudioOwner(@Nullable ResourceSupplier<IAudio> supplier, boolean openAudio) {
		if (supplier == null) return null;
		for (int i = this.activeLayouts.size() - 1; i >= 0; i--) {
			Layout layout = this.activeLayouts.get(i);
			ResourceSupplier<IAudio> layoutSupplier = openAudio ? layout.openAudio : layout.closeAudio;
			if (layoutSupplier == supplier) return layout;
		}
		return null;
	}

	private boolean isLayerForScreen(@Nullable Screen screen) {
		return screen != null && ScreenIdentifierHandler.isIdentifierOfScreen(this.getScreenIdentifier(), screen);
	}

	@SuppressWarnings("all")
	protected boolean shouldCustomize(@Nullable Screen screen) {
		if (screen == null) return false;
		if (ScreenCustomizationLayerHandler.isBeforeFinishInitialMinecraftReload() && !this.loadEarly) return false;
		if (!ScreenIdentifierHandler.isIdentifierOfScreen(this.getScreenIdentifier(), screen)) return false;
		if (!ScreenCustomization.isCustomizationEnabledForScreen(screen)) return false;
		return true;
	}

	public static class ThreadCaller {
		AtomicBoolean running = new AtomicBoolean(true);
	}

	public static class RandomLayoutContainer {

		public static final Map<String, String> CACHED_PICKS = new HashMap<>();
		
		public final String id;
		protected List<Layout> layouts = new ArrayList<>();
		@Nullable
		protected String cachedGroupIdentifier = null;
		
		public ScreenCustomizationLayer parent;
		
		public RandomLayoutContainer(String id, ScreenCustomizationLayer parent) {
			this.id = id;
			this.parent = parent;
		}
		
		public List<Layout> getLayouts() {
			return this.layouts;
		}
		
		public void addLayout(Layout layout) {
			this.layouts.add(layout);
		}
		
		public void addLayouts(List<Layout> layouts) {
			this.layouts.addAll(layouts);
		}
		
		public void clearLayouts() {
			this.layouts.clear();
		}

		public boolean isOnlyFirstTime() {
			for (Layout l : this.layouts) {
				if (l.randomOnlyFirstTime) return true;
			}
			return false;
		}

		public boolean isUniversalGroup() {
			if (this.layouts.isEmpty()) return false;
			for (Layout l : this.layouts) {
				if (!l.isUniversalLayout()) return false;
			}
			return true;
		}

		public String getGroupIdentifier() {
			if (this.cachedGroupIdentifier != null) return this.cachedGroupIdentifier;
			if (this.layouts.isEmpty()) {
				this.cachedGroupIdentifier = ScreenCustomization.generateUniqueIdentifier();
			} else {
				List<String> layoutIds = new ArrayList<>();
				for (Layout l : this.layouts) {
					layoutIds.add(l.runtimeLayoutIdentifier);
				}
				layoutIds.sort(Comparator.naturalOrder());
				StringBuilder id = new StringBuilder();
				for (String s : layoutIds) {
					id.append(s);
				}
				this.cachedGroupIdentifier = id.toString();
			}
			return this.cachedGroupIdentifier;
		}
		
		@Nullable
		public Layout getRandomLayout() {

			if (!this.layouts.isEmpty()) {

				String cachedPickedLayoutIdentifier = CACHED_PICKS.get(this.getGroupIdentifier());

				// Reset cache when it's a new screen
				if (!this.isOnlyFirstTime() && ScreenCustomization.isNewMenu()) {
					cachedPickedLayoutIdentifier = null;
				}

				// Return cached layout if there is one and it's still valid
				if (cachedPickedLayoutIdentifier != null) {
					if (LayoutHandler.isLayoutLoaded(cachedPickedLayoutIdentifier)) {
						for (Layout layout : this.layouts) {
							if (layout.runtimeLayoutIdentifier.equals(cachedPickedLayoutIdentifier)) return layout;
						}
					} else {
						this.reset(true);
					}
				}

				// Resetting the group could cause it to not have any layouts anymore, so check again just to be sure
				if (this.layouts.isEmpty()) return null;

				// Pick a random layout from the group, cache it and then return it
				int i = MathUtils.getRandomNumberInRange(0, this.layouts.size()-1);
				Layout layout = this.layouts.get(i);
				CACHED_PICKS.put(this.getGroupIdentifier(), layout.runtimeLayoutIdentifier);
				return layout;

			}

			return null;

		}

		public void garbageCollectInvalidLayouts() {
			this.layouts.removeIf(layout -> !LayoutHandler.isLayoutLoaded(layout.runtimeLayoutIdentifier));
		}

		public void reset(boolean keepValidLayouts) {
			CACHED_PICKS.remove(this.getGroupIdentifier());
			this.garbageCollectInvalidLayouts();
			this.cachedGroupIdentifier = null;
			if (!keepValidLayouts) this.layouts.clear();
		}

	}

}
