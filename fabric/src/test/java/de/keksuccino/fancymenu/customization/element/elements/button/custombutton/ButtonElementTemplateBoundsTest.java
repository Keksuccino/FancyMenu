package de.keksuccino.fancymenu.customization.element.elements.button.custombutton;

import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.anchor.ElementAnchorPoints;
import de.keksuccino.fancymenu.customization.element.container.ElementContainer;
import de.keksuccino.fancymenu.customization.element.elements.slider.v2.SliderElement;
import de.keksuccino.fancymenu.customization.element.elements.slider.v2.SliderElementBuilder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ButtonElementTemplateBoundsTest {

    @Test
    void templateThatSharesItsSizeGivesButtonsItsSize() {
        TestButton button = new TestButton(100, 20, template(50, 40, true, true));

        assertSize(button, 50, 40);
    }

    @Test
    void templateOnlySharesTheSizesItIsSetUpToShare() {
        assertSize(new TestButton(100, 20, template(50, 40, false, false)), 100, 20);
        assertSize(new TestButton(100, 20, template(50, 40, true, false)), 50, 20);
        assertSize(new TestButton(100, 20, template(50, 40, false, true)), 100, 40);
    }

    @Test
    void templateKeepsItsOwnSize() {
        TestButton template = template(50, 40, true, true);

        assertSize(template, 50, 40);
    }

    @Test
    void templateThatSharesItsPositionMovesButtons() {
        TestButton template = sharingTemplate();
        TestButton button = new TestButton(100, 20, template);
        placeAt(button, new TestContainer(false), 5, 6);

        assertPosition(button, 30, 40);
        template.templateApplyPosX = false;
        assertPosition(button, 5, 40);
        template.templateApplyPosY = false;
        assertPosition(button, 5, 6);
    }

    @Test
    void containersThatArrangeButtonsStillGiveThemTheirBox() {
        TestButton button = new TestButton(100, 20, sharingTemplate());
        button.setParentContainer(new TestContainer(true));
        button.getContainerLink().setManagedBox(8, 16, 120, 50);

        // The template size is the size the button has on its own, which is what the container lays it out with
        assertEquals(50, button.getNaturalWidth());
        assertEquals(40, button.getNaturalHeight());
        assertSize(button, 120, 50);
        assertPosition(button, 8, 16);
    }

    @Test
    void templateThatSharesItsSizeGivesSlidersItsSize() {
        assertSize(new TestSlider(100, 20, template(50, 40, true, true)), 50, 40);
        assertSize(new TestSlider(100, 20, template(50, 40, true, false)), 50, 20);
        assertSize(new TestSlider(100, 20, template(50, 40, false, true)), 100, 40);
        assertSize(new TestSlider(100, 20, null), 100, 20);
    }

    @Test
    void templateThatSharesItsPositionMovesSliders() {
        TestButton template = sharingTemplate();
        TestSlider slider = new TestSlider(100, 20, template);
        placeAt(slider, new TestContainer(false), 5, 6);

        assertPosition(slider, 30, 40);
        template.templateApplyPosX = false;
        template.templateApplyPosY = false;
        assertPosition(slider, 5, 6);
    }

    @Test
    void containersThatArrangeSlidersStillGiveThemTheirBox() {
        TestSlider slider = new TestSlider(100, 20, sharingTemplate());
        slider.setParentContainer(new TestContainer(true));
        slider.getContainerLink().setManagedBox(8, 16, 120, 50);

        assertEquals(50, slider.getNaturalWidth());
        assertEquals(40, slider.getNaturalHeight());
        assertSize(slider, 120, 50);
        assertPosition(slider, 8, 16);
    }

    private static void assertSize(@NotNull AbstractElement element, int width, int height) {
        assertEquals(width, element.getAbsoluteWidth());
        assertEquals(height, element.getAbsoluteHeight());
    }

    private static void assertPosition(@NotNull AbstractElement element, int x, int y) {
        assertEquals(x, element.getAbsoluteX());
        assertEquals(y, element.getAbsoluteY());
        assertEquals(x, element.getAbsoluteXWithoutParallax());
        assertEquals(y, element.getAbsoluteYWithoutParallax());
    }

    private static TestButton template(int width, int height, boolean shareWidth, boolean shareHeight) {
        TestButton template = new TestButton(width, height, null);
        template.isTemplate = true;
        template.templateApplyWidth = shareWidth;
        template.templateApplyHeight = shareHeight;
        return template;
    }

    /** A 50x40 template at 30|40 that shares its size and its position. */
    private static TestButton sharingTemplate() {
        TestButton template = template(50, 40, true, true);
        template.templateApplyPosX = true;
        template.templateApplyPosY = true;
        placeAt(template, new TestContainer(false), 30, 40);
        return template;
    }

    /** Puts the element into a container, because positioning it on the screen would ask the game for the screen, which tests don't have. */
    private static void placeAt(@NotNull AbstractElement element, @NotNull TestContainer container, int x, int y) {
        element.setParentContainer(container);
        element.anchorPoint = ElementAnchorPoints.TOP_LEFT;
        element.posOffsetX = x;
        element.posOffsetY = y;
        element.stayOnScreen = false;
    }

    /** A button with a fixed template, because looking the active template up needs the screen of the game, which tests don't have. */
    private static final class TestButton extends ButtonElement {

        @Nullable
        private final ButtonElement template;

        private TestButton(int width, int height, @Nullable ButtonElement template) {
            super(new ButtonElementBuilder());
            this.baseWidth = width;
            this.baseHeight = height;
            this.template = template;
        }

        @Override
        public @NotNull ButtonElement getPropertySource() {
            return (this.template != null) ? this.template : this;
        }

        /** Auto-sizing asks the game for the size of the screen, which tests don't have. */
        @Override
        public void updateAutoSizing(boolean ignoreLastTickScreenSize) {
        }

    }

    /** The slider counterpart of {@link TestButton}. */
    private static final class TestSlider extends SliderElement {

        @Nullable
        private final ButtonElement template;
        /** The constructor of the element builds the slider, which places it on the screen, and tests have no screen. */
        private boolean constructed;

        private TestSlider(int width, int height, @Nullable ButtonElement template) {
            super(new SliderElementBuilder());
            this.baseWidth = width;
            this.baseHeight = height;
            this.template = template;
            this.constructed = true;
        }

        @Override
        public ButtonElement getPropertySource() {
            return this.template;
        }

        @Override
        public void updateAutoSizing(boolean ignoreLastTickScreenSize) {
        }

        @Override
        public int getAbsoluteX() {
            return this.constructed ? super.getAbsoluteX() : 0;
        }

        @Override
        public int getAbsoluteY() {
            return this.constructed ? super.getAbsoluteY() : 0;
        }

    }

    /** A container with its content at the top left of the screen, which arranges its children or leaves them their own place. */
    private static final class TestContainer implements ElementContainer {

        private final ButtonElement element = new ButtonElement(new ButtonElementBuilder());
        private final boolean arrangesChildren;

        private TestContainer(boolean arrangesChildren) {
            this.arrangesChildren = arrangesChildren;
        }

        @Override
        public @NotNull AbstractElement getContainerElement() {
            return this.element;
        }

        @Override
        public void setContainerChildren(@NotNull List<? extends AbstractElement> children) {
        }

        @Override
        public int getContentWidth() {
            return 300;
        }

        @Override
        public int getContentHeight() {
            return 300;
        }

        @Override
        public int getContentScreenX() {
            return 0;
        }

        @Override
        public int getContentScreenY() {
            return 0;
        }

        @Override
        public boolean arrangesChildren() {
            return this.arrangesChildren;
        }

        @Override
        public void refreshChildBoxes() {
        }

        @Override
        public boolean isScreenPointVisible(double screenX, double screenY) {
            return true;
        }

        @Override
        public boolean clipToShownArea(int @NotNull [] area) {
            return true;
        }

        @Override
        public boolean isShowingChildren() {
            return true;
        }

        @Override
        public float getChildOpacity() {
            return 1.0F;
        }

        @Override
        public boolean isCollapsedInLayerList() {
            return false;
        }

        @Override
        public void setCollapsedInLayerList(boolean collapsed) {
        }

    }

}
