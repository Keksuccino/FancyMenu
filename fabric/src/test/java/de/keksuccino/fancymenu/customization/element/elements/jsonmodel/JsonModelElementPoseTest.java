package de.keksuccino.fancymenu.customization.element.elements.jsonmodel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Vector3f;
import com.mojang.math.Vector4f;
import net.minecraft.client.renderer.block.model.ItemTransform;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonModelElementPoseTest {

    private static final float EPSILON = 0.0001F;
    private static final float CENTER_X = 100.0F;
    private static final float CENTER_Y = 50.0F;
    private static final float SCALE = 20.0F;

    @Test
    void modelTopShowsAboveItsCenterWithoutMirroringLeftAndRight() {
        PoseStack pose = createPose(null);

        Vector3f top = transformPosition(pose, 0.5F, 1.0F, 0.5F);
        Vector3f bottom = transformPosition(pose, 0.5F, 0.0F, 0.5F);
        Vector3f east = transformPosition(pose, 1.0F, 0.5F, 0.5F);

        // GUI Y points down, so the top of the model has to end up at a smaller Y than its center
        assertAll(() -> assertEquals(CENTER_X, top.x(), EPSILON), () -> assertEquals(CENTER_Y - (SCALE / 2.0F), top.y(), EPSILON), () -> assertEquals(CENTER_Y + (SCALE / 2.0F), bottom.y(), EPSILON), () -> assertEquals(CENTER_X + (SCALE / 2.0F), east.x(), EPSILON), () -> assertEquals(CENTER_Y, east.y(), EPSILON));
    }

    @Test
    void faceNormalsFollowTheFlippedYAxisAndStayUnitLength() {
        PoseStack pose = createPose(null);

        Vector3f up = transformNormal(pose, 0.0F, 1.0F, 0.0F);
        Vector3f east = transformNormal(pose, 1.0F, 0.0F, 0.0F);
        Vector3f south = transformNormal(pose, 0.0F, 0.0F, 1.0F);

        assertAll(() -> assertEquals(0.0F, up.x(), EPSILON), () -> assertEquals(-1.0F, up.y(), EPSILON), () -> assertEquals(0.0F, up.z(), EPSILON), () -> assertEquals(1.0F, east.x(), EPSILON), () -> assertEquals(0.0F, east.y(), EPSILON), () -> assertEquals(0.0F, south.y(), EPSILON), () -> assertEquals(1.0F, south.z(), EPSILON));
    }

    @Test
    void blockGuiDisplayTransformShowsTheTopFaceAtTheTop() {
        // The GUI display transform of vanilla's block model, which most block models inherit
        ItemTransform blockGuiTransform = new ItemTransform(new Vector3f(30.0F, 225.0F, 0.0F), new Vector3f(0.0F, 0.0F, 0.0F), new Vector3f(0.625F, 0.625F, 0.625F));
        PoseStack pose = createPose(blockGuiTransform);

        Vector3f topCenter = transformPosition(pose, 0.5F, 1.0F, 0.5F);
        Vector3f up = transformNormal(pose, 0.0F, 1.0F, 0.0F);

        assertAll(() -> assertTrue(topCenter.y() < CENTER_Y, "top face center at GUI Y " + topCenter.y()), () -> assertTrue(up.y() < 0.0F, "top face normal " + up), () -> assertEquals(1.0F, (float) Math.sqrt((up.x() * up.x()) + (up.y() * up.y()) + (up.z() * up.z())), EPSILON));
    }

    @NotNull
    private static PoseStack createPose(@Nullable ItemTransform displayTransform) {
        PoseStack pose = new PoseStack();
        JsonModelElement.applyModelPose(pose, CENTER_X, CENTER_Y, SCALE, 0.0F, 0.0F, 0.0F, displayTransform, 0.0F, 0.0F, 0.0F);
        return pose;
    }

    @NotNull
    private static Vector3f transformPosition(@NotNull PoseStack pose, float x, float y, float z) {
        Vector4f position = new Vector4f(x, y, z, 1.0F);
        position.transform(pose.last().pose());
        return new Vector3f(position.x(), position.y(), position.z());
    }

    @NotNull
    private static Vector3f transformNormal(@NotNull PoseStack pose, float x, float y, float z) {
        Vector3f normal = new Vector3f(x, y, z);
        normal.transform(pose.last().normal());
        return normal;
    }

}
