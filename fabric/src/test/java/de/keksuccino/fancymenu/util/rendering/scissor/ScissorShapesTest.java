package de.keksuccino.fancymenu.util.rendering.scissor;

import de.keksuccino.fancymenu.util.rendering.RenderRotationUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScissorShapesTest {

    @AfterEach
    void resetRenderState() {
        ScissorShapes.resetFollowingPose();
        RenderRotationUtil.resetActiveRenderRotation_FancyMenu();
    }

    @Test
    void rotationsOutsideOfRotatedElementsKeepVanillaScissors() {
        // Figura flips the pose by 180 degrees around the X axis, then enables the scissor of a Tab list portrait in screen coordinates
        setRotationAroundAxis(1.0F, 0.0F, 0.0F, 180.0F);
        assertFalse(ScissorShapes.shouldFollowPose());
        setRotationAroundAxis(0.0F, 0.0F, 1.0F, 30.0F);
        assertFalse(ScissorShapes.shouldFollowPose());
    }

    @Test
    void scissorsFollowThePoseWhileARotatedElementRenders() {
        setRotationAroundAxis(0.0F, 0.0F, 1.0F, 30.0F);
        ScissorShapes.beginFollowingPose();
        assertTrue(ScissorShapes.shouldFollowPose());
        ScissorShapes.endFollowingPose();
        assertFalse(ScissorShapes.shouldFollowPose());
    }

    @Test
    void scissorsFollowThePoseWhileATiltedElementRenders() {
        setRotationAroundAxis(1.0F, 0.0F, 0.0F, 40.0F);
        ScissorShapes.beginFollowingPose();
        assertTrue(ScissorShapes.shouldFollowPose());
        setRotationAroundAxis(0.0F, 1.0F, 0.0F, -25.0F);
        assertTrue(ScissorShapes.shouldFollowPose());
    }

    @Test
    void unrotatedPosesNeedNoFollowing() {
        ScissorShapes.beginFollowingPose();
        assertFalse(ScissorShapes.shouldFollowPose());
    }

    @Test
    void nestedElementsFollowThePoseUntilTheOuterOneEnds() {
        setRotationAroundAxis(0.0F, 0.0F, 1.0F, 45.0F);
        ScissorShapes.beginFollowingPose();
        ScissorShapes.beginFollowingPose();
        ScissorShapes.endFollowingPose();
        assertTrue(ScissorShapes.shouldFollowPose());
        ScissorShapes.endFollowingPose();
        assertFalse(ScissorShapes.shouldFollowPose());
    }

    @Test
    void resetStopsFollowingAndExtraEndsDoNothing() {
        setRotationAroundAxis(0.0F, 0.0F, 1.0F, 45.0F);
        ScissorShapes.beginFollowingPose();
        ScissorShapes.beginFollowingPose();
        ScissorShapes.resetFollowingPose();
        assertFalse(ScissorShapes.shouldFollowPose());
        // An end without a begin must not make the next element's begin count for nothing
        ScissorShapes.endFollowingPose();
        ScissorShapes.beginFollowingPose();
        assertTrue(ScissorShapes.shouldFollowPose());
    }

    private static void setRotationAroundAxis(float axisX, float axisY, float axisZ, float degrees) {
        double halfAngle = Math.toRadians(degrees) / 2.0;
        float sin = (float)Math.sin(halfAngle);
        RenderRotationUtil.RotationState rotation = new RenderRotationUtil.RotationState();
        rotation.x = axisX * sin;
        rotation.y = axisY * sin;
        rotation.z = axisZ * sin;
        rotation.w = (float)Math.cos(halfAngle);
        RenderRotationUtil.setActiveRenderRotation_FancyMenu(rotation);
    }

}
