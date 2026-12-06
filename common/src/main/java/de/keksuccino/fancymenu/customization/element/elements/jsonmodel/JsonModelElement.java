package de.keksuccino.fancymenu.customization.element.elements.jsonmodel;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.mixin.mixins.common.client.AccessorMixinBlockModel;
import de.keksuccino.fancymenu.util.MinecraftResourceReloadObserver;
import de.keksuccino.fancymenu.util.file.FileFilter;
import de.keksuccino.fancymenu.util.file.type.types.FileTypes;
import de.keksuccino.fancymenu.util.properties.Property;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.RenderingUtils;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.text.IText;
import de.keksuccino.fancymenu.util.resource.resources.texture.ITexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.ItemModelGenerator;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.awt.Color;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public class JsonModelElement extends AbstractElement {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final FaceBakery FACE_BAKERY = new FaceBakery();
    private static final ItemModelGenerator ITEM_MODEL_GENERATOR = new ItemModelGenerator();
    private static final ModelParentChainResolver<ResourceLocation, BlockModel> PARENT_CHAIN_RESOLVER = new ModelParentChainResolver<>();
    /** Counts the finished Minecraft resource reloads, so the parent model caches of elements never outlive their ResourceManager data. **/
    private static final AtomicLong RESOURCE_RELOAD_GENERATION = new AtomicLong();

    static {
        MinecraftResourceReloadObserver.addReloadListener(action -> {
            if (action == MinecraftResourceReloadObserver.ReloadAction.FINISHED) RESOURCE_RELOAD_GENERATION.incrementAndGet();
        });
    }

    public final Property<ResourceSupplier<IText>> modelSource = putProperty(Property.resourceSupplierProperty( IText.class, "model_source", null, "fancymenu.elements.json_model.model_source", true, true, true, file -> FileTypes.JSON_TEXT.isFileTypeLocal(file) ));
    public final Property<ResourceSupplier<ITexture>> textureSource = putProperty(Property.resourceSupplierProperty( ITexture.class, "texture_source", null, "fancymenu.elements.json_model.texture_source", true, true, true, FileFilter.IMAGE_FILE_FILTER ));
    public final Property.BooleanProperty useTextureOverride = putProperty(Property.booleanProperty( "use_texture_override", false, "fancymenu.elements.json_model.use_texture_override" ));
    public final Property.BooleanProperty useModelDisplayTransform = putProperty(Property.booleanProperty( "use_model_display_transform", true, "fancymenu.elements.json_model.use_model_display_transform" ));
    public final Property.BooleanProperty renderTranslucent = putProperty(Property.booleanProperty( "render_translucent", false, "fancymenu.elements.json_model.render_translucent" ));

    public final Property.FloatProperty modelScale = putProperty(Property.floatProperty( "model_scale", 1.0F, "fancymenu.elements.json_model.model_scale", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty modelRotationX = putProperty(Property.floatProperty( "model_rotation_x", 0.0F, "fancymenu.elements.json_model.model_rotation_x", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty modelRotationY = putProperty(Property.floatProperty( "model_rotation_y", 0.0F, "fancymenu.elements.json_model.model_rotation_y", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty modelRotationZ = putProperty(Property.floatProperty( "model_rotation_z", 0.0F, "fancymenu.elements.json_model.model_rotation_z", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty modelOffsetX = putProperty(Property.floatProperty( "model_offset_x", 0.0F, "fancymenu.elements.json_model.model_offset_x", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty modelOffsetY = putProperty(Property.floatProperty( "model_offset_y", 0.0F, "fancymenu.elements.json_model.model_offset_y", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty modelOffsetZ = putProperty(Property.floatProperty( "model_offset_z", 0.0F, "fancymenu.elements.json_model.model_offset_z", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));

    public final Property.ColorProperty lightHue = putProperty(Property.hexColorProperty( "light_hue", "#FFFFFF", true, "fancymenu.elements.json_model.light_hue" ));
    public final Property.FloatProperty lightRotationX = putProperty(Property.floatProperty( "light_rotation_x", 0.0F, "fancymenu.elements.json_model.light_rotation_x", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty lightRotationY = putProperty(Property.floatProperty( "light_rotation_y", 0.0F, "fancymenu.elements.json_model.light_rotation_y", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty lightRotationZ = putProperty(Property.floatProperty( "light_rotation_z", 0.0F, "fancymenu.elements.json_model.light_rotation_z", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty light0X = putProperty(Property.floatProperty( "light_0_x", 0.2F, "fancymenu.elements.json_model.light_0_x", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty light0Y = putProperty(Property.floatProperty( "light_0_y", -1.0F, "fancymenu.elements.json_model.light_0_y", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty light0Z = putProperty(Property.floatProperty( "light_0_z", 1.0F, "fancymenu.elements.json_model.light_0_z", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty light1X = putProperty(Property.floatProperty( "light_1_x", -0.2F, "fancymenu.elements.json_model.light_1_x", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty light1Y = putProperty(Property.floatProperty( "light_1_y", -1.0F, "fancymenu.elements.json_model.light_1_y", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));
    public final Property.FloatProperty light1Z = putProperty(Property.floatProperty( "light_1_z", 0.0F, "fancymenu.elements.json_model.light_1_z", Property.NumericInputBehavior.<Float>builder().freeInput().build() ));

    @Nullable
    private String lastModelSource = null;
    @Nullable
    private String lastTextureSource = null;
    @Nullable
    private ResourceSupplier<IText> lastModelSupplier = null;
    @Nullable
    private ResourceSupplier<ITexture> lastTextureSupplier = null;
    @Nullable
    private IText lastModelResource = null;
    @Nullable
    private ITexture lastTextureResource = null;
    @Nullable
    private ResourceLocation lastOverrideTextureLocation = null;
    private int lastOverrideTextureWidth = 0;
    private int lastOverrideTextureHeight = 0;
    private boolean lastOverrideTextureReady = false;
    private boolean lastOverrideTextureReadFailed = false;
    private boolean lastModelResourceReadFailed = false;
    private boolean lastUseTextureOverride = false;
    private long lastParentResourceGeneration = RESOURCE_RELOAD_GENERATION.get();
    private long modelInputRevision = 0L;
    private final Map<ResourceLocation, BlockModel> parentModelCache = new ConcurrentHashMap<>();
    private final ModelBuildAttemptTracker modelBuildAttempts = new ModelBuildAttemptTracker();
    private final ModelCacheLifecycle<JsonModelCache> modelCache = new ModelCacheLifecycle<>();

    public JsonModelElement(@NotNull ElementBuilder<?, ?> builder) {
        super(builder);
        this.setSupportsRotation(false);
        this.setSupportsTilting(false);
    }

    @Override
    public void onDestroyElement() {
        super.onDestroyElement();
        this.modelCache.destroy();
        this.parentModelCache.clear();
    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partial) {

        if (!this.shouldRender()) {
            return;
        }

        this.ensureModelCache();

        JsonModelCache cache = this.modelCache.current();
        if (cache == null) {
            if (isEditor()) {
                RenderingUtils.renderMissing(graphics, this.getAbsoluteX(), this.getAbsoluteY(), this.getAbsoluteWidth(), this.getAbsoluteHeight());
            }
            return;
        }

        int width = this.getAbsoluteWidth();
        int height = this.getAbsoluteHeight();
        int minSize = Math.min(width, height);
        if (minSize <= 0) {
            return;
        }

        float scale = Math.max(0.0001F, minSize * this.modelScale.getFloat());
        float centerX = this.getAbsoluteX() + (width / 2.0F);
        float centerY = this.getAbsoluteY() + (height / 2.0F);

        PoseStack pose = graphics.pose();
        pose.pushPose();
        ItemTransform displayTransform = this.useModelDisplayTransform.getBoolean() ? cache.model().getTransforms().getTransform(ItemDisplayContext.GUI) : null;
        applyModelPose(pose, centerX, centerY, scale, this.modelOffsetX.getFloat(), this.modelOffsetY.getFloat(), this.modelOffsetZ.getFloat(), displayTransform, this.modelRotationX.getFloat(), this.modelRotationY.getFloat(), this.modelRotationZ.getFloat());

        this.applyLightSettings();

        DrawableColor lightColor = this.lightHue.getDrawable();
        float r = 1.0F;
        float g = 1.0F;
        float b = 1.0F;
        float a = this.opacity;
        if (lightColor != null && lightColor != DrawableColor.EMPTY) {
            Color color = lightColor.getColor();
            r = color.getRed() / 255.0F;
            g = color.getGreen() / 255.0F;
            b = color.getBlue() / 255.0F;
            a = (color.getAlpha() / 255.0F) * this.opacity;
        }

        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();

        RenderType renderType = this.renderTranslucent.getBoolean()
                ? RenderType.entityTranslucent(cache.renderTexture())
                : RenderType.entityCutoutNoCull(cache.renderTexture());

        MultiBufferSource.BufferSource buffer = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer consumer = buffer.getBuffer(renderType);
        renderModelQuads(cache.model(), pose, consumer, r, g, b, a);
        buffer.endBatch();

        RenderSystem.enableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();

        Lighting.setupFor3DItems();
        RenderingUtils.resetShaderColor(graphics);
        pose.popPose();
    }

    private void applyLightSettings() {
        Vector3f light0 = new Vector3f(this.light0X.getFloat(), this.light0Y.getFloat(), this.light0Z.getFloat());
        Vector3f light1 = new Vector3f(this.light1X.getFloat(), this.light1Y.getFloat(), this.light1Z.getFloat());

        Quaternionf rotation = new Quaternionf().rotationXYZ(
                (float) Math.toRadians(this.lightRotationX.getFloat()),
                (float) Math.toRadians(this.lightRotationY.getFloat()),
                (float) Math.toRadians(this.lightRotationZ.getFloat())
        );
        rotation.transform(light0);
        rotation.transform(light1);
        light0.normalize();
        light1.normalize();
        RenderSystem.setShaderLights(light0, light1);
    }

    /**
     * Puts a model into the GUI, centered at the given point, with one block of the model being {@code scale} GUI pixels big.<br>
     * Y of models points up, but Y of the GUI points down, so the pose flips Y like vanilla does for items in the GUI.
     * Without the flip, models show upside down.
     *
     * @param displayTransform The GUI display transform of the model, or {@code null} to not use it.
     */
    static void applyModelPose(@NotNull PoseStack pose, float centerX, float centerY, float scale, float offsetX, float offsetY, float offsetZ, @Nullable ItemTransform displayTransform, float rotationX, float rotationY, float rotationZ) {
        pose.translate(centerX, centerY, 200.0F);
        pose.translate(offsetX, offsetY, offsetZ);
        pose.scale(scale, -scale, scale);

        if (displayTransform != null) {
            displayTransform.apply(false, pose);
        }

        pose.mulPose(new Quaternionf().rotationXYZ(
                (float) Math.toRadians(rotationX),
                (float) Math.toRadians(rotationY),
                (float) Math.toRadians(rotationZ)
        ));

        pose.translate(-0.5F, -0.5F, -0.5F);
    }

    private void renderModelQuads(@NotNull BakedModel model, @NotNull PoseStack poseStack, @NotNull VertexConsumer consumer, float r, float g, float b, float a) {
        RandomSource random = RandomSource.create();
        int light = LightTexture.FULL_BRIGHT;
        int overlay = OverlayTexture.NO_OVERLAY;
        PoseStack.Pose pose = poseStack.last();

        for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.values()) {
            random.setSeed(42L);
            List<BakedQuad> quads = model.getQuads(null, direction, random);
            for (BakedQuad quad : quads) {
                consumer.putBulkData(pose, quad, r, g, b, a, light, overlay);
            }
        }
        random.setSeed(42L);
        List<BakedQuad> quads = model.getQuads(null, null, random);
        for (BakedQuad quad : quads) {
            consumer.putBulkData(pose, quad, r, g, b, a, light, overlay);
        }
    }

    private void ensureModelCache() {
        if (this.modelCache.isDestroyed()) return;

        ResourceSupplier<IText> modelSupplier = null;
        String modelKey = null;
        IText modelResource = null;
        List<String> modelLines = null;
        RuntimeException modelResourceReadFailure = null;
        try {
            modelSupplier = this.modelSource.get();
            if (modelSupplier != null) {
                modelKey = modelSupplier.getSourceWithPrefix();
                modelResource = modelSupplier.get();
                if (modelResource != null && modelResource.isReady()) modelLines = modelResource.getTextLines();
            }
        } catch (RuntimeException ex) {
            modelResourceReadFailure = ex;
        }
        boolean modelResourceReadFailed = modelResourceReadFailure != null;

        boolean override = this.useTextureOverride.getBoolean();
        ResourceSupplier<ITexture> textureSupplier = null;
        String textureKey = null;
        ITexture textureResource = null;
        ResourceLocation overrideTextureLocation = null;
        int overrideTextureWidth = 0;
        int overrideTextureHeight = 0;
        boolean overrideTextureReady = false;
        RuntimeException overrideTextureReadFailure = null;
        try {
            if (override) {
                textureSupplier = this.textureSource.get();
                if (textureSupplier != null) {
                    textureKey = textureSupplier.getSourceWithPrefix();
                    textureResource = textureSupplier.get();
                    if (textureResource != null && textureResource.isReady()) {
                        overrideTextureLocation = textureResource.getResourceLocation();
                        if (overrideTextureLocation != null) {
                            overrideTextureWidth = Math.max(1, textureResource.getWidth());
                            overrideTextureHeight = Math.max(1, textureResource.getHeight());
                            overrideTextureReady = true;
                        }
                    }
                }
            }
        } catch (RuntimeException ex) {
            overrideTextureReadFailure = ex;
        }
        boolean overrideTextureReadFailed = overrideTextureReadFailure != null;

        long parentResourceGeneration = RESOURCE_RELOAD_GENERATION.get();
        boolean modelSupplierChanged = modelSupplier != this.lastModelSupplier;
        boolean modelSourceChanged = !Objects.equals(modelKey, this.lastModelSource);
        boolean modelResourceChanged = modelResource != this.lastModelResource;
        boolean modelReadStateChanged = modelResourceReadFailed != this.lastModelResourceReadFailed;
        boolean textureSupplierChanged = textureSupplier != this.lastTextureSupplier;
        boolean textureSourceChanged = !Objects.equals(textureKey, this.lastTextureSource);
        boolean textureResourceChanged = textureResource != this.lastTextureResource;
        // Animated textures can change their render location while they stay the same resource, which only requires rebinding the texture, not rebuilding the model
        boolean textureRenderLocationChanged = !Objects.equals(overrideTextureLocation, this.lastOverrideTextureLocation);
        boolean textureStateChanged = (textureResource != this.lastTextureResource) || (overrideTextureWidth != this.lastOverrideTextureWidth) || (overrideTextureHeight != this.lastOverrideTextureHeight) || (overrideTextureReady != this.lastOverrideTextureReady) || (overrideTextureReadFailed != this.lastOverrideTextureReadFailed);
        boolean overrideChanged = override != this.lastUseTextureOverride;
        boolean parentResourcesChanged = parentResourceGeneration != this.lastParentResourceGeneration;
        boolean inputStateChanged = modelSupplierChanged || modelSourceChanged || modelResourceChanged || modelReadStateChanged || textureSupplierChanged || textureSourceChanged || textureStateChanged || overrideChanged || parentResourcesChanged;
        boolean newModelResourceReadFailure = modelResourceReadFailed && (!this.lastModelResourceReadFailed || modelSupplierChanged || modelSourceChanged || modelResourceChanged || parentResourcesChanged);
        boolean newOverrideTextureReadFailure = overrideTextureReadFailed && (!this.lastOverrideTextureReadFailed || textureSupplierChanged || textureSourceChanged || textureResourceChanged || textureStateChanged || parentResourcesChanged);

        if (inputStateChanged) {
            this.modelInputRevision++;
            this.modelCache.invalidate();
            if (modelSupplierChanged || modelSourceChanged || modelResourceChanged || parentResourcesChanged) this.parentModelCache.clear();
            this.lastModelSupplier = modelSupplier;
            this.lastTextureSupplier = textureSupplier;
            this.lastModelSource = modelKey;
            this.lastTextureSource = textureKey;
            this.lastModelResource = modelResource;
            this.lastTextureResource = textureResource;
            this.lastOverrideTextureLocation = overrideTextureLocation;
            this.lastOverrideTextureWidth = overrideTextureWidth;
            this.lastOverrideTextureHeight = overrideTextureHeight;
            this.lastOverrideTextureReady = overrideTextureReady;
            this.lastOverrideTextureReadFailed = overrideTextureReadFailed;
            this.lastModelResourceReadFailed = modelResourceReadFailed;
            this.lastUseTextureOverride = override;
            this.lastParentResourceGeneration = parentResourceGeneration;
        } else if (textureRenderLocationChanged) {
            // The texture got a new location while it stayed the same resource; the baked full-texture UVs remain valid.
            this.lastOverrideTextureLocation = overrideTextureLocation;
            JsonModelCache cache = this.modelCache.current();
            if (cache != null && overrideTextureReady) cache.updateRenderTexture(overrideTextureLocation);
        }
        if (newModelResourceReadFailure) LOGGER.error("[FANCYMENU] Failed to inspect JSON model source '{}'; the element will retry when the resource becomes readable", modelKey, modelResourceReadFailure);
        if (newOverrideTextureReadFailure) LOGGER.error("[FANCYMENU] Failed to inspect JSON model override texture '{}'; the element will retry when the resource becomes readable", textureKey, overrideTextureReadFailure);

        ModelBuildAttemptTracker.Observation observation;
        try {
            observation = this.modelBuildAttempts.observe(this.modelInputRevision, modelLines);
        } catch (RuntimeException ignored) {
            // A custom asynchronous IText may mutate its list during comparison/copying. Retry once it publishes a stable view.
            return;
        }
        if (observation.contentChanged()) {
            this.parentModelCache.clear();
            if (!inputStateChanged) this.modelCache.invalidate();
        }

        if (modelResourceReadFailed || overrideTextureReadFailed || this.modelCache.current() != null || !observation.hasContent() || (override && !overrideTextureReady)) return;
        ModelBuildAttemptTracker.Attempt attempt = this.modelBuildAttempts.beginAttempt();
        if (attempt == null) return;

        OverrideTextureInput overrideTextureInput = override ? new OverrideTextureInput(Objects.requireNonNull(overrideTextureLocation), overrideTextureWidth, overrideTextureHeight) : null;
        this.buildModelCache(attempt, overrideTextureInput, modelKey);
    }

    private void buildModelCache(@NotNull ModelBuildAttemptTracker.Attempt attempt, @Nullable OverrideTextureInput overrideTextureInput, @Nullable String modelSource) {
        ModelCacheLifecycle.BuildToken buildToken = this.modelCache.beginBuild();
        if (buildToken == null) return;
        try (ModelBuildResourceScope resources = new ModelBuildResourceScope()) {
            String json = attempt.modelJson();
            BlockModel model = BlockModel.fromString(json);
            model.name = modelSource != null ? modelSource : "fancymenu_json_model";
            ModelParentChainResolver.Resolution<ResourceLocation, BlockModel> resolution = this.collectModelChain(model);
            if (!resolution.isUsable()) {
                this.logParentChainFailure(resolution, modelSource);
                return;
            }
            model.resolveParents(this::resolveParentModel);

            TextureData overrideTexture = null;
            ModelTextureSprite overrideSprite = null;
            if (overrideTextureInput != null) {
                overrideSprite = resources.own(ModelTextureSprite.create(overrideTextureInput.location(), overrideTextureInput.width(), overrideTextureInput.height()));
                overrideTexture = new TextureData(overrideTextureInput.location(), overrideSprite);
            }

            final TextureData overrideTextureFinal = overrideTexture;
            java.util.function.Function<Material, TextureAtlasSprite> spriteGetter = material -> {
                if (overrideTextureFinal != null) return overrideTextureFinal.sprite();
                return material.sprite();
            };

            BlockModel bakeModel = model;
            if (bakeModel.getRootModel() == ModelBakery.GENERATION_MARKER) {
                bakeModel = ITEM_MODEL_GENERATOR.generateBlockModel(spriteGetter, model);
            }

            BakedModel bakedModel = bakeBlockModel(bakeModel, overrideTextureFinal, spriteGetter);
            ResourceLocation renderTexture = overrideTextureFinal != null ? overrideTextureFinal.renderLocation() : TextureAtlas.LOCATION_BLOCKS;
            JsonModelCache candidate = new JsonModelCache(bakedModel, renderTexture, overrideSprite);
            if (overrideSprite != null) resources.replaceOwnership(overrideSprite, candidate);
            else resources.own(candidate);
            this.modelCache.publish(buildToken, resources.transfer(candidate));
        } catch (Exception ex) {
            String source = modelSource != null ? modelSource : "fancymenu_json_model";
            LOGGER.error("[FANCYMENU] Failed to load JSON model element '{}'", source, ex);
        }
    }

    @NotNull
    private ModelParentChainResolver.Resolution<ResourceLocation, BlockModel> collectModelChain(@NotNull BlockModel model) {
        return PARENT_CHAIN_RESOLVER.resolve(model, JsonModelElement::getParentLocation, this::resolveParentModel, parent -> parent.getPath().startsWith("builtin/"));
    }

    @Nullable
    private static ResourceLocation getParentLocation(@NotNull BlockModel model) {
        return ((AccessorMixinBlockModel)(Object)model).getParentLocation_FancyMenu();
    }

    private void logParentChainFailure(@NotNull ModelParentChainResolver.Resolution<ResourceLocation, BlockModel> resolution, @Nullable String modelSource) {
        String source = modelSource != null ? modelSource : "fancymenu_json_model";
        if (resolution.status() == ModelParentChainResolver.Status.CYCLE) {
            LOGGER.error("[FANCYMENU] JSON model '{}' has a cyclic parent chain: {}", source, formatIdentifierPath(resolution.diagnosticPath()));
            return;
        }
        if (resolution.status() == ModelParentChainResolver.Status.DEPTH_LIMIT) {
            LOGGER.error("[FANCYMENU] JSON model '{}' exceeds the maximum parent depth of {}. Resolved path: {}. Refusing to resolve next parent: {}", source, ModelParentChainResolver.DEFAULT_MAX_PARENT_DEPTH, formatIdentifierPath(resolution.diagnosticPath()), resolution.nextParent());
        }
    }

    @NotNull
    private static String formatIdentifierPath(@NotNull List<ResourceLocation> path) {
        StringBuilder builder = new StringBuilder();
        for (ResourceLocation identifier : path) {
            if (!builder.isEmpty()) builder.append(" -> ");
            builder.append(identifier);
        }
        return builder.toString();
    }

    @Nullable
    private BlockModel resolveParentModel(@NotNull ResourceLocation location) {
        if (this.parentModelCache.containsKey(location)) {
            return this.parentModelCache.get(location);
        }

        try {
            BlockModel model;
            String path = location.getPath();
            if ("builtin/generated".equals(path)) {
                model = ModelBakery.GENERATION_MARKER;
            } else if ("builtin/entity".equals(path)) {
                model = ModelBakery.BLOCK_ENTITY_MARKER;
            } else if ("builtin/missing".equals(path)) {
                model = BlockModel.fromString(ModelBakery.MISSING_MODEL_MESH);
            } else {
                ResourceLocation fileLocation = ModelBakery.MODEL_LISTER.idToFile(location);
                try (var stream = Minecraft.getInstance().getResourceManager().open(fileLocation)) {
                    model = BlockModel.fromStream(new java.io.InputStreamReader(stream));
                }
            }
            model.name = location.toString();
            this.parentModelCache.put(location, model);
            return model;
        } catch (Exception ex) {
            LOGGER.error("[FANCYMENU] Failed to resolve model parent: " + location, ex);
        }

        return null;
    }

    private BakedModel bakeBlockModel(@NotNull BlockModel model, @Nullable TextureData overrideTexture, @NotNull java.util.function.Function<Material, TextureAtlasSprite> spriteGetter) {
        SimpleBakedModel.Builder builder = new SimpleBakedModel.Builder(model, ItemOverrides.EMPTY, true);

        TextureAtlasSprite particleSprite = overrideTexture != null ? overrideTexture.sprite() : spriteGetter.apply(model.getMaterial("particle"));
        builder.particle(particleSprite);

        Map<String, TextureAtlasSprite> spriteCache = new HashMap<>();

        for (BlockElement element : model.getElements()) {
            for (Map.Entry<net.minecraft.core.Direction, BlockElementFace> entry : element.faces.entrySet()) {
                BlockElementFace face = entry.getValue();
                TextureAtlasSprite sprite = overrideTexture != null ? overrideTexture.sprite() : spriteCache.computeIfAbsent(face.texture(), key -> {
                    Material material = model.getMaterial(key);
                    return spriteGetter.apply(material);
                });
                BakedQuad quad = FACE_BAKERY.bakeQuad(
                        element.from,
                        element.to,
                        face,
                        sprite,
                        entry.getKey(),
                        BlockModelRotation.X0_Y0,
                        element.rotation,
                        element.shade
                );
                builder.addUnculledFace(quad);
            }
        }

        return builder.build();
    }

    private record TextureData(@NotNull ResourceLocation renderLocation, @NotNull ModelTextureSprite sprite) {
    }

    private record OverrideTextureInput(@NotNull ResourceLocation location, int width, int height) {
    }

    private static final class JsonModelCache implements AutoCloseable {

        private final BakedModel model;
        private volatile ResourceLocation renderTexture;
        @Nullable
        private final ModelTextureSprite overrideSprite;
        private final AtomicBoolean closed = new AtomicBoolean();

        private JsonModelCache(@NotNull BakedModel model, @NotNull ResourceLocation renderTexture, @Nullable ModelTextureSprite overrideSprite) {
            this.model = Objects.requireNonNull(model);
            this.renderTexture = Objects.requireNonNull(renderTexture);
            this.overrideSprite = overrideSprite;
        }

        @NotNull
        private BakedModel model() {
            return this.model;
        }

        @NotNull
        private ResourceLocation renderTexture() {
            return this.renderTexture;
        }

        private void updateRenderTexture(@NotNull ResourceLocation renderTexture) {
            this.renderTexture = Objects.requireNonNull(renderTexture);
        }

        @Override
        public void close() {
            if (this.closed.compareAndSet(false, true) && this.overrideSprite != null) this.overrideSprite.close();
        }

    }

    private static final class ModelTextureSprite extends TextureAtlasSprite implements AutoCloseable {

        private final AtomicBoolean closed = new AtomicBoolean();

        private ModelTextureSprite(@NotNull ResourceLocation textureLocation, @NotNull SpriteContents contents, int width, int height) {
            super(textureLocation, contents, width, height, 0, 0);
        }

        @NotNull
        private static ModelTextureSprite create(@NotNull ResourceLocation textureLocation, int width, int height) {
            try (ModelBuildResourceScope resources = new ModelBuildResourceScope()) {
                NativeImage image = resources.own(new NativeImage(width, height, true));
                SpriteContents contents = new SpriteContents(textureLocation, new net.minecraft.client.resources.metadata.animation.FrameSize(width, height), image, ResourceMetadata.EMPTY);
                resources.replaceOwnership(image, contents);
                ModelTextureSprite sprite = new ModelTextureSprite(textureLocation, contents, width, height);
                resources.replaceOwnership(contents, sprite);
                return resources.transfer(sprite);
            }
        }

        @Override
        public void close() {
            if (this.closed.compareAndSet(false, true)) this.contents().close();
        }
    }

}
