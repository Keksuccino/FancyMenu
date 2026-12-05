package de.keksuccino.fancymenu.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.Window;
import de.keksuccino.fancymenu.FancyMenu;
import de.keksuccino.fancymenu.WelcomeWindowBody;
import de.keksuccino.fancymenu.customization.ScreenCustomization;
import de.keksuccino.fancymenu.customization.customgui.CustomGuiHandler;
import de.keksuccino.fancymenu.customization.gameintro.GameIntroOverlay;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;
import de.keksuccino.fancymenu.customization.screen.identifier.ScreenIdentifierHandler;
import de.keksuccino.fancymenu.customization.global.SeamlessWorldLoadingHandler;
import de.keksuccino.fancymenu.customization.listener.listeners.Listeners;
import de.keksuccino.fancymenu.customization.listener.listeners.OnStartLookingAtBlockListener;
import de.keksuccino.fancymenu.customization.listener.listeners.OnStartLookingAtEntityListener;
import de.keksuccino.fancymenu.customization.listener.listeners.OnStopLookingAtBlockListener;
import de.keksuccino.fancymenu.customization.listener.listeners.OnStopLookingAtEntityListener;
import de.keksuccino.fancymenu.customization.listener.listeners.helpers.WorldSessionTracker;
import de.keksuccino.fancymenu.util.MouseUtil;
import de.keksuccino.fancymenu.util.ScreenUtils;
import de.keksuccino.fancymenu.util.event.acara.EventHandler;
import de.keksuccino.fancymenu.events.screen.*;
import de.keksuccino.fancymenu.events.ticking.ClientTickEvent;
import de.keksuccino.fancymenu.util.rinku.BrowserHandler;
import de.keksuccino.fancymenu.util.rinku.RinkuUtil;
import de.keksuccino.fancymenu.util.lifecycle.ClientShutdownHandler;
import de.keksuccino.fancymenu.util.rendering.ui.pipwindow.PipableScreen;
import de.keksuccino.fancymenu.util.rendering.ui.screen.ScreenOverlayHandler;
import de.keksuccino.fancymenu.util.rendering.ui.screen.scrollnormalizer.ScrollScreenNormalizer;
import de.keksuccino.fancymenu.util.player.CameraRotationObserver;
import de.keksuccino.fancymenu.util.player.PlayerPositionObserver;
import de.keksuccino.fancymenu.util.threading.MainThreadTaskExecutor;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.window.LoadingOverlayResizeTaskGate;
import de.keksuccino.fancymenu.util.window.OffscreenTestClient;
import de.keksuccino.fancymenu.util.window.WindowHandler;
import java.net.SocketAddress;
import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.Minecraft;

@Mixin(value = Minecraft.class)
public class MixinMinecraft {

	@Shadow @Nullable public Screen screen;
	@Shadow @Nullable public ClientLevel level;
	@Shadow @Nullable public LocalPlayer player;
	@Shadow @Nullable public HitResult hitResult;
	@Shadow @Nullable private Overlay overlay;

    @Unique private static final String UNKNOWN_SERVER_IP_FANCYMENU = "ERROR";
	@Unique private static final double ENTITY_LOOK_DISTANCE_FANCYMENU = 20.0D;
	@Unique private static final double BLOCK_LOOK_DISTANCE_FANCYMENU = OnStartLookingAtBlockListener.MAX_LOOK_DISTANCE;
	@Unique private static final Logger LOGGER_FANCYMENU = LogManager.getLogger();

	@Unique private boolean lateClientInitDone_FancyMenu = false;
	@Unique @Nullable private Screen lastScreen_FancyMenu = null;
	@Unique private boolean initialLoadingOverlayShown_FancyMenu = false;
	@Unique private boolean windowIconRefreshedAfterLoading_FancyMenu = false;
	@Unique private boolean hasActiveServerConnection_FancyMenu;
	@Unique private boolean pendingServerJoinEvent_FancyMenu;
	@Unique @Nullable private String lastServerIp_FancyMenu;
	@Unique private boolean quitListenerFired_FancyMenu;
	@Unique private boolean blockLookTrackingWasDormant_FancyMenu;
	@Unique private boolean entityLookTrackingWasDormant_FancyMenu;

	@Inject(method = "stop", at = @At("HEAD"))
	private void before_stop_FancyMenu(CallbackInfo info) {
		if (!this.quitListenerFired_FancyMenu) {
			this.quitListenerFired_FancyMenu = true;
			if (Listeners.ON_QUIT_MINECRAFT.hasInstancesListening()) Listeners.ON_QUIT_MINECRAFT.onQuitMinecraft();
		}
	}

	/** @reason Keep FancyMenu resources alive for any final shutdown screen, then release them before Minecraft tears down rendering infrastructure. */
	@Inject(method = "close", at = @At("HEAD"))
	private void before_close_FancyMenu(CallbackInfo info) {
		ClientShutdownHandler.shutdown();
	}

	@Inject(method = "doWorldLoad(Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;Lnet/minecraft/server/packs/repository/PackRepository;Lnet/minecraft/server/WorldStem;Ljava/util/Optional;Z)V", at = @At("HEAD"))
	private void before_doWorldLoad_FancyMenu(LevelStorageAccess levelStorage, PackRepository packRepository, WorldStem worldStem, Optional<GameRules> gameRules, boolean newWorld, CallbackInfo info) {
		try {
			if (levelStorage != null && worldStem != null) {
				Path savePath = levelStorage.getLevelPath(LevelResource.ROOT).toAbsolutePath();
				String iconPath = levelStorage.getIconFile().map(path -> path.toAbsolutePath().toString()).orElse(null);
				String worldName = worldStem.worldDataAndGenSettings().data().getLevelName();
				WorldSessionTracker.prepareSession(worldName, savePath.toString(), iconPath, newWorld);
			} else {
				WorldSessionTracker.clearSession();
			}
		} catch (Exception ex) {
			LOGGER_FANCYMENU.error("[FANCYMENU] Failed to prepare world session data!", ex);
			WorldSessionTracker.clearSession();
		}
	}

	@Inject(method = "setOverlay", at = @At("HEAD"))
	private void before_setOverlay_FancyMenu(@Nullable Overlay overlay, CallbackInfo info) {
		if ((this.overlay != overlay) && (this.overlay instanceof GameIntroOverlay gameIntroOverlay)) {
			gameIntroOverlay.onReplaced();
		}
		if (!this.lateClientInitDone_FancyMenu) {
			this.lateClientInitDone_FancyMenu = true;
			FancyMenu.lateClientInit();
		}
	}

	/** @reason The initial icon updates happen before resource loading; refreshing after the accepted loading-overlay exit makes the custom icon visible before the first unobscured screen frame. */
	@Inject(method = "setOverlay", at = @At("TAIL"))
	private void after_setOverlay_FancyMenu(@Nullable Overlay overlay, CallbackInfo info) {
		// Vanilla only sets the window icon while it builds the client, so only the end of the initial loading overlay needs a refresh, never later reload overlays
		if (this.windowIconRefreshedAfterLoading_FancyMenu) return;
		if (this.overlay instanceof LoadingOverlay) {
			this.initialLoadingOverlayShown_FancyMenu = true;
		} else if (this.initialLoadingOverlayShown_FancyMenu) {
			this.windowIconRefreshedAfterLoading_FancyMenu = true;
			WindowHandler.updateCustomWindowIcon();
		}
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void head_tick_FancyMenu(CallbackInfo info) {

        MouseUtil.tick();

        ScreenOverlayHandler.INSTANCE.tick();
        CameraRotationObserver.tick();
        PlayerPositionObserver.tick();

		if (this.pendingServerJoinEvent_FancyMenu && this.player != null) {
			this.fireServerJoined_FancyMenu();
		}

		if (RinkuUtil.isRinkuLoaded()) BrowserHandler.tick();

		for (Runnable r : MainThreadTaskExecutor.getAndClearQueue(MainThreadTaskExecutor.ExecuteTiming.PRE_CLIENT_TICK)) {
			try {
				r.run();
			} catch (Exception e) {
				LOGGER_FANCYMENU.error("[FANCYMENU] Error while executing PRE_CLIENT_TICK MainThread task!", e);
			}
		}

		EventHandler.INSTANCE.postEvent(new ClientTickEvent.Pre());

	}

	@Inject(method = "tick", at = @At("RETURN"))
	private void afterGameTickFancyMenu(CallbackInfo info) {
		EventHandler.INSTANCE.postEvent(new ClientTickEvent.Post());
		for (Runnable r : MainThreadTaskExecutor.getAndClearQueue(MainThreadTaskExecutor.ExecuteTiming.POST_CLIENT_TICK)) {
			try {
				r.run();
			} catch (Exception e) {
				LOGGER_FANCYMENU.error("[FANCYMENU] Error while executing POST_CLIENT_TICK MainThread task!", e);
			}
		}
	}

	@Inject(method = "pick(F)V", at = @At("TAIL"))
	private void tail_onPick_FancyMenu(float partialTicks, CallbackInfo info) {
		OnStartLookingAtBlockListener startBlockListener = Listeners.ON_START_LOOKING_AT_BLOCK;
		OnStopLookingAtBlockListener stopBlockListener = Listeners.ON_STOP_LOOKING_AT_BLOCK;
		OnStartLookingAtEntityListener startLookingListener = Listeners.ON_START_LOOKING_AT_ENTITY;
		OnStopLookingAtEntityListener stopLookingListener = Listeners.ON_STOP_LOOKING_AT_ENTITY;
		boolean checkEntity = startLookingListener.shouldCheckLookingAt();
		boolean checkBlock = startBlockListener.shouldCheckLookingAt();
		boolean notifyNewEntityTarget = checkEntity && !this.entityLookTrackingWasDormant_FancyMenu;
		boolean notifyNewBlockTarget = checkBlock && !this.blockLookTrackingWasDormant_FancyMenu;

		if (checkEntity) {
			this.entityLookTrackingWasDormant_FancyMenu = false;
		} else {
			this.entityLookTrackingWasDormant_FancyMenu = true;
			startLookingListener.clearCurrentEntity();
		}
		if (checkBlock) {
			this.blockLookTrackingWasDormant_FancyMenu = false;
		} else {
			this.blockLookTrackingWasDormant_FancyMenu = true;
			startBlockListener.clearCurrentBlock();
		}
		if (!checkEntity && !checkBlock) return;

		Minecraft self = (Minecraft)(Object)this;
		HitResult hitResult = this.hitResult;

		if (hitResult == null) {
			if (checkBlock) stopLookingBlock_FancyMenu(startBlockListener, stopBlockListener);
			if (checkEntity) stopLooking_FancyMenu(startLookingListener, stopLookingListener);
			return;
		}

		Entity cameraEntity = self.getCameraEntity();
		if (cameraEntity == null) {
			if (checkBlock) stopLookingBlock_FancyMenu(startBlockListener, stopBlockListener);
			if (checkEntity) stopLooking_FancyMenu(startLookingListener, stopLookingListener);
			return;
		}

		Vec3 eyePosition = cameraEntity.getEyePosition(partialTicks);

		if (checkEntity) {
			EntityHitResult extendedEntityHit = findExtendedEntityHit_FancyMenu(cameraEntity, partialTicks);

			if (extendedEntityHit == null && hitResult instanceof EntityHitResult vanillaEntityHit) {
				extendedEntityHit = vanillaEntityHit;
			}

			if (extendedEntityHit != null) {
				Entity targetEntity = extendedEntityHit.getEntity();
				double distance = extendedEntityHit.getLocation().distanceTo(eyePosition);
				startLookingListener.onLookAtEntity(targetEntity, distance, notifyNewEntityTarget);
				stopLookingBlock_FancyMenu(startBlockListener, stopBlockListener);
				return;
			}
			stopLooking_FancyMenu(startLookingListener, stopLookingListener);
		}

		if (checkBlock) {
			if (!(this.level instanceof ClientLevel clientLevel)) {
				stopLookingBlock_FancyMenu(startBlockListener, stopBlockListener);
				return;
			}

			HitResult blockPickResult = cameraEntity.pick(BLOCK_LOOK_DISTANCE_FANCYMENU, partialTicks, false);
			if (!(blockPickResult instanceof BlockHitResult blockHitResult) || blockHitResult.getType() != HitResult.Type.BLOCK) {
				stopLookingBlock_FancyMenu(startBlockListener, stopBlockListener);
				return;
			}

			BlockPos blockPos = blockHitResult.getBlockPos();
			BlockState blockState = clientLevel.getBlockState(blockPos);
			if (blockState.isAir()) {
				stopLookingBlock_FancyMenu(startBlockListener, stopBlockListener);
				return;
			}

			double distanceSqr = blockHitResult.getLocation().distanceToSqr(eyePosition);
			if (distanceSqr > BLOCK_LOOK_DISTANCE_FANCYMENU * BLOCK_LOOK_DISTANCE_FANCYMENU) {
				stopLookingBlock_FancyMenu(startBlockListener, stopBlockListener);
				return;
			}

			OnStartLookingAtBlockListener.LookedBlockData previousBlock = startBlockListener.getCurrentBlockData();
			if (previousBlock != null) {
				boolean sameBlock = previousBlock.blockPos().equals(blockPos)
						&& previousBlock.blockState().equals(blockState)
						&& previousBlock.levelKey().equals(clientLevel.dimension());
				if (!sameBlock && stopBlockListener.hasInstancesListening()) {
					stopBlockListener.onStopLooking(previousBlock);
				}
			}

			startBlockListener.onLookAtBlock(clientLevel, blockHitResult, Math.sqrt(distanceSqr), notifyNewBlockTarget);
		}
	}

	@Inject(method = "setLevel", at = @At("TAIL"))
	private void afterSetLevelFancyMenu(ClientLevel clientLevel, CallbackInfo info) {
		Minecraft self = (Minecraft)(Object)this;

		if (clientLevel == null) {
			return;
		}
		if (self.isLocalServer()) {
			return;
		}
		if (this.hasActiveServerConnection_FancyMenu || this.pendingServerJoinEvent_FancyMenu) {
			return;
		}

		String serverIp = this.fetchCurrentServerIp_FancyMenu();
		this.lastServerIp_FancyMenu = serverIp;

		if (this.player != null) {
			this.fireServerJoined_FancyMenu();
		} else {
			this.pendingServerJoinEvent_FancyMenu = true;
		}
	}
	@Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;tick()V"))
	private void beforeScreenTickFancyMenu(CallbackInfo info) {
		if (this.screen == null) return;
		EventHandler.INSTANCE.postEvent(new ScreenTickEvent.Pre(this.screen));
	}

	@Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;tick()V", shift = At.Shift.AFTER))
	private void afterScreenTickFancyMenu(CallbackInfo info) {
		if (this.screen == null) return;
		EventHandler.INSTANCE.postEvent(new ScreenTickEvent.Post(this.screen));
	}

	@Inject(at = @At(value = "HEAD"), method = "createTitle", cancellable = true)
	private void changeWindowTitleFancyMenu(CallbackInfoReturnable<String> info) {
		String title = WindowHandler.getCustomWindowTitle();
		if (title != null) {
			info.setReturnValue(title);
		}
	}

	@Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
	private void before_setScreen_FancyMenu(Screen screen, CallbackInfo info) {

        if (ScreenUtils.areSetScreenCallsBlocked()) {
            info.cancel();
            return;
        }

//        // This routes setScreen() calls inside PipWindows through the actual window instead of normal MC
//        PiPWindow pip = PiPWindowHandler.INSTANCE.getLastClickedWindowThisTick();
//        if (pip != null) {
//            pip.setScreen(screen);
//            info.cancel();
//            return;
//        }

        if (screen instanceof PipableScreen) {
            throw new RuntimeException("[FANCYMENU] PipableScreens can't be set as normal screens! They are meant to be used only for PiPWindows! Failed to open as normal screen: " + screen);
        }

		// This is just for giving FM the correct screen identifiers for all possible scenarios
		if ((screen == null) && (this.level == null)) {
			screen = new TitleScreen();
		} else if ((screen == null) && ((this.player != null) && this.player.isDeadOrDying())) {
			if (this.player.shouldShowDeathScreen()) {
				screen = new DeathScreen(null, this.level.getLevelData().isHardcore(), this.player);
			}
		}
		final Screen finalScreen = screen;

		if ((Minecraft.getInstance().screen instanceof LayoutEditorScreen e) && !(screen instanceof LayoutEditorScreen)) {
			e.layout.menuBackgrounds.forEach(menuBackground -> {
				menuBackground.onCloseScreen(e, finalScreen);
				menuBackground.onDisableOrRemove();
			});
			e.getAllElements().forEach(element -> {
				element.element.onCloseScreen(e, finalScreen);
				element.element.onDestroyElement();
			});
		}

		if (screen instanceof LayoutEditorScreen e) {
			e.justOpened = true;
		}

		this.lastScreen_FancyMenu = this.screen;

		// Reset GUI scale in case some layout changed it
		RenderingUtils.resetGuiScale();

        // Open Welcome window. Off-screen test clients never get it: it blocks all other input, and closing it opens the docs in the browser of the user.
		if (FancyMenu.getOptions().showWelcomeScreen.getValue() && !FancyMenu.getOptions().modpackMode.getValue() && (screen instanceof TitleScreen) && !OffscreenTestClient.isEnabled()) {
            FancyMenu.getOptions().showWelcomeScreen.setValue(false);
			WelcomeWindowBody.openInWindow();
		}

		// Handle Overrides
		Screen overrideWith = CustomGuiHandler.beforeSetScreen(screen);
		if (overrideWith != null) {
			info.cancel();
			Minecraft.getInstance().setScreen(overrideWith);
			return;
		}

		if ((screen != null) && (screen != this.screen) && Listeners.ON_OPEN_SCREEN.hasInstancesListening()) {
			Screen cachedCurrent = this.screen;
			Listeners.ON_OPEN_SCREEN.onScreenOpened(screen);
			if (cachedCurrent != this.screen) {
				info.cancel();
			}
		}

	}

	@Inject(method = "setScreen", at = @At("RETURN"))
	private void after_setScreen_FancyMenu(Screen screen, CallbackInfo info) {

		boolean newScreenType = false;
		if ((this.lastScreen_FancyMenu == null) && (this.screen != null)) {
			newScreenType = true;
		} else if ((this.lastScreen_FancyMenu != null) && (this.screen == null)) {
			newScreenType = true;
		} else if ((this.lastScreen_FancyMenu != null) && (this.screen != null)) {
			String lastId = ScreenIdentifierHandler.getIdentifierOfScreen(this.lastScreen_FancyMenu);
			String newId = ScreenIdentifierHandler.getIdentifierOfScreen(this.screen);
			if (!lastId.equals(newId)) {
				newScreenType = true;
			}
		}

		if (newScreenType) ScreenCustomization.onSwitchingToNewScreenType(this.screen, this.lastScreen_FancyMenu);

	}

    /** @reason The replacement screen must not receive the remainder of a press that started on an overlay from the old screen. */
    @Inject(method = "setScreen", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;screen:Lnet/minecraft/client/gui/screens/Screen;", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER))
    private void after_screenAssignment_in_setScreen_FancyMenu(Screen screen, CallbackInfo info) {
        // NeoForge can cancel its opening event before this assignment, so resetting at setScreen HEAD would detach a press from a screen that remains active.
        ScreenOverlayHandler.INSTANCE.detachMouseCaptures();
    }

	@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("HEAD"))
	private void beforeDisconnectFancyMenu(Screen screen, boolean keepDownloadedResourcePacks, boolean updateLevelInEngines, CallbackInfo info) {
		this.fireServerLeft_FancyMenu();
	}

	@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("RETURN"))
	private void afterDisconnectFancyMenu(Screen screen, boolean keepDownloadedResourcePacks, boolean updateLevelInEngines, CallbackInfo info) {
		SeamlessWorldLoadingHandler.clearCapture();
	}

	@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;", opcode = Opcodes.PUTFIELD, ordinal = 0, shift = At.Shift.BEFORE))
	private void beforeLevelClearedWorldLeftFancyMenu(Screen screen, boolean keepDownloadedResourcePacks, boolean updateLevelInEngines, CallbackInfo info) {
		WorldSessionTracker.handleWorldLeft(Minecraft.class.cast(this));
	}
	@Inject(method = "clearClientLevel", at = @At("HEAD"))
	private void beforeClearClientLevelFancyMenu(Screen nextScreen, CallbackInfo info) {
		WorldSessionTracker.captureSnapshot(Minecraft.class.cast(this));
		this.fireServerLeft_FancyMenu();
		WorldSessionTracker.handleWorldLeft(Minecraft.class.cast(this));
	}

	@Inject(method = "clearClientLevel", at = @At("RETURN"))
	private void afterClearClientLevelFancyMenu(Screen nextScreen, CallbackInfo info) {
		SeamlessWorldLoadingHandler.clearCapture();
	}

    /** @reason Init.Pre listeners may change the GUI scale, so init needs the refreshed scaled dimensions. */
    @WrapOperation(method = "setScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;init(II)V"))
    private void wrap_init_FancyMenu(Screen instance, int width, int height, Operation<Void> original) {
        EventHandler.INSTANCE.postEvent(new InitOrResizeScreenStartingEvent(instance, InitOrResizeScreenEvent.InitializationPhase.INIT));
        EventHandler.INSTANCE.postEvent(new InitOrResizeScreenEvent.Pre(instance, InitOrResizeScreenEvent.InitializationPhase.INIT));
        Window window = Minecraft.getInstance().getWindow();
        original.call(instance, window.getGuiScaledWidth(), window.getGuiScaledHeight());
    }

	@Inject(method = "setScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateTitle()V"))
	private void afterInitCurrentScreenFancyMenu(Screen screen, CallbackInfo info) {
		if (screen != null) {
			ScrollScreenNormalizer.normalizeScrollableScreen(screen);
			EventHandler.INSTANCE.postEvent(new InitOrResizeScreenEvent.Post(screen, InitOrResizeScreenEvent.InitializationPhase.INIT));
			EventHandler.INSTANCE.postEvent(new InitOrResizeScreenCompletedEvent(screen, InitOrResizeScreenEvent.InitializationPhase.INIT));
			EventHandler.INSTANCE.postEvent(new OpenScreenPostInitEvent(screen));
		}
	}

	@Inject(method = "setScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;removed()V"))
	private void beforeScreenRemovedFancyMenu(Screen screen, CallbackInfo info) {
		if (this.screen == null) return;
		EventHandler.INSTANCE.postEvent(new CloseScreenEvent(this.screen, screen));
	}

	/** @reason Fire FancyMenu close screen listeners after the screen was removed. */
	@Inject(method = "setScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;removed()V", shift = At.Shift.AFTER))
	private void afterScreenRemovedFancyMenu(Screen screen, CallbackInfo info) {
		if (this.lastScreen_FancyMenu != null && Listeners.ON_CLOSE_SCREEN.hasInstancesListening()) {
			Listeners.ON_CLOSE_SCREEN.onScreenClosed(this.lastScreen_FancyMenu);
		}
	}

	@Inject(method = "setScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;added()V"))
	private void beforeScreenAddedFancyMenu(Screen screen, CallbackInfo info) {
		if (this.screen == null) return;
		EventHandler.INSTANCE.postEvent(new OpenScreenEvent(this.screen));
	}


	/** @reason Holds back the queued main thread tasks after a fullscreen switch or resize during the loading overlay, until a frame with the new window size is on screen (see LoadingOverlayResizeTaskGate). */
	@WrapWithCondition(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runAllTasks()V"))
	private boolean wrap_runAllTasks_in_runTick_FancyMenu(Minecraft instance) {
		return LoadingOverlayResizeTaskGate.INSTANCE.shouldRunTasks(this.overlay instanceof LoadingOverlay);
	}

	@Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;flipFrame(Lcom/mojang/blaze3d/TracyFrameCapture;)V"))
	private void before_flipFrame_in_renderFrame_FancyMenu(boolean advanceGameTime, CallbackInfo info) {
		RenderTarget frame = ((Minecraft)(Object)this).getMainRenderTarget();
		LoadingOverlayResizeTaskGate.INSTANCE.onFramePresenting(frame.width, frame.height);
	}

	@Inject(method = "resizeGui", at = @At("HEAD"))
	private void before_resizeGui_FancyMenu(CallbackInfo info) {
		Window window = ((Minecraft)(Object)this).getWindow();
		LoadingOverlayResizeTaskGate.INSTANCE.onDisplayResized(this.overlay instanceof LoadingOverlay, window.getWidth(), window.getHeight());
	}

	@Inject(method = "resizeGui", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;setGuiScale(I)V", shift = At.Shift.AFTER))
	private void beforeResizeCurrentScreenFancyMenu(CallbackInfo info) {
		if (this.screen != null) {
			RenderingUtils.resetGuiScale();
			EventHandler.INSTANCE.postEvent(new InitOrResizeScreenStartingEvent(this.screen, InitOrResizeScreenEvent.InitializationPhase.RESIZE));
			EventHandler.INSTANCE.postEvent(new InitOrResizeScreenEvent.Pre(this.screen, InitOrResizeScreenEvent.InitializationPhase.RESIZE));
		}
	}

	@Inject(method = "resizeGui", at = @At("TAIL"))
	private void afterResizeCurrentScreenFancyMenu(CallbackInfo info) {
		if (this.screen != null) {
			ScrollScreenNormalizer.normalizeScrollableScreen(this.screen);
			EventHandler.INSTANCE.postEvent(new InitOrResizeScreenEvent.Post(this.screen, InitOrResizeScreenEvent.InitializationPhase.RESIZE));
			EventHandler.INSTANCE.postEvent(new InitOrResizeScreenCompletedEvent(this.screen, InitOrResizeScreenEvent.InitializationPhase.RESIZE));
		}
	}

	@Unique
	private void fireServerLeft_FancyMenu() {
		if (!this.hasActiveServerConnection_FancyMenu) {
			SeamlessWorldLoadingHandler.finishServerLoad();
			this.pendingServerJoinEvent_FancyMenu = false;
			this.lastServerIp_FancyMenu = null;
			return;
		}

		String serverIp = (this.lastServerIp_FancyMenu != null && !this.lastServerIp_FancyMenu.isBlank())
				? this.lastServerIp_FancyMenu
				: UNKNOWN_SERVER_IP_FANCYMENU;
		if (!UNKNOWN_SERVER_IP_FANCYMENU.equals(serverIp)) {
			SeamlessWorldLoadingHandler.saveAndClearServerCapture(serverIp);
		}
		SeamlessWorldLoadingHandler.finishServerLoad();
		if (Listeners.ON_SERVER_LEFT.hasInstancesListening()) Listeners.ON_SERVER_LEFT.onServerLeft(serverIp);
		this.hasActiveServerConnection_FancyMenu = false;
		this.pendingServerJoinEvent_FancyMenu = false;
		this.lastServerIp_FancyMenu = null;
	}

	@Unique
	private void fireServerJoined_FancyMenu() {
		if (this.hasActiveServerConnection_FancyMenu) {
			return;
		}
		if (this.lastServerIp_FancyMenu == null || this.lastServerIp_FancyMenu.isBlank() || UNKNOWN_SERVER_IP_FANCYMENU.equals(this.lastServerIp_FancyMenu)) {
			this.lastServerIp_FancyMenu = this.fetchCurrentServerIp_FancyMenu();
		}

		String serverIp = (this.lastServerIp_FancyMenu != null && !this.lastServerIp_FancyMenu.isBlank())
				? this.lastServerIp_FancyMenu
				: UNKNOWN_SERVER_IP_FANCYMENU;
		this.pendingServerJoinEvent_FancyMenu = false;
		this.hasActiveServerConnection_FancyMenu = true;
		if (!UNKNOWN_SERVER_IP_FANCYMENU.equals(serverIp)) {
			SeamlessWorldLoadingHandler.startServerCapture(serverIp);
		}
		SeamlessWorldLoadingHandler.finishServerLoad();
		if (Listeners.ON_SERVER_JOINED.hasInstancesListening()) Listeners.ON_SERVER_JOINED.onServerJoined(serverIp);
	}

	@Unique
	private String fetchCurrentServerIp_FancyMenu() {
		Minecraft self = (Minecraft)(Object)this;
		ServerData serverData = self.getCurrentServer();
		if (serverData != null && serverData.ip != null && !serverData.ip.isBlank()) {
			return serverData.ip;
		}

		ClientPacketListener listener = self.getConnection();
		if (listener != null) {
			Connection connection = listener.getConnection();
			if (connection != null) {
				SocketAddress address = connection.getRemoteAddress();
				if (address != null) {
					String resolved = address.toString();
					if (resolved != null) {
						resolved = resolved.trim();
						if (!resolved.isEmpty()) {
							if (resolved.startsWith("/")) {
								resolved = resolved.substring(1);
							}
							if (!resolved.isEmpty()) {
								return resolved;
							}
						}
					}
				}
			}
		}

		return UNKNOWN_SERVER_IP_FANCYMENU;
	}

	@Unique
	private static void stopLooking_FancyMenu(OnStartLookingAtEntityListener startListener, OnStopLookingAtEntityListener stopListener) {
		OnStartLookingAtEntityListener.LookedEntityData previousEntity = startListener.getCurrentEntityData();
		if (previousEntity != null) {
			if (stopListener.hasInstancesListening()) stopListener.onStopLooking(previousEntity);
			startListener.clearCurrentEntity();
		}
	}

	@Unique
	private static void stopLookingBlock_FancyMenu(OnStartLookingAtBlockListener startListener, OnStopLookingAtBlockListener stopListener) {
		OnStartLookingAtBlockListener.LookedBlockData previousBlock = startListener.getCurrentBlockData();
		if (previousBlock != null && stopListener.hasInstancesListening()) {
			stopListener.onStopLooking(previousBlock);
		}
		startListener.clearCurrentBlock();
	}

	@Unique
	@Nullable
	private static EntityHitResult findExtendedEntityHit_FancyMenu(Entity cameraEntity, float partialTicks) {
		Vec3 eyePosition = cameraEntity.getEyePosition(partialTicks);
		Vec3 viewVector = cameraEntity.getViewVector(partialTicks);
		Vec3 reachVector = eyePosition.add(viewVector.scale(ENTITY_LOOK_DISTANCE_FANCYMENU));
		AABB searchBox = cameraEntity.getBoundingBox().expandTowards(viewVector.scale(ENTITY_LOOK_DISTANCE_FANCYMENU)).inflate(1.0D);
		double maxDistanceSqr = ENTITY_LOOK_DISTANCE_FANCYMENU * ENTITY_LOOK_DISTANCE_FANCYMENU;

		EntityHitResult entityHitResult = ProjectileUtil.getEntityHitResult(
			cameraEntity,
			eyePosition,
			reachVector,
			searchBox,
			entity -> !entity.isSpectator() && entity.isPickable(),
			maxDistanceSqr
		);

		if (entityHitResult == null) {
			return null;
		}

		Vec3 hitLocation = entityHitResult.getLocation();
		double entityDistanceSqr = hitLocation.distanceToSqr(eyePosition);
		if (entityDistanceSqr > maxDistanceSqr) {
			return null;
		}

		HitResult blockHitResult = cameraEntity.pick(ENTITY_LOOK_DISTANCE_FANCYMENU, partialTicks, false);
		if (blockHitResult != null && blockHitResult.getType() != HitResult.Type.MISS) {
			double blockDistanceSqr = blockHitResult.getLocation().distanceToSqr(eyePosition);
			if (blockDistanceSqr <= entityDistanceSqr) {
				return null;
			}
		}

		return entityHitResult;
	}

}
