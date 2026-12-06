package de.keksuccino.fancymenu.customization.element.elements.button.custombutton;

import de.keksuccino.fancymenu.customization.element.AbstractElement;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ButtonElementTemplateLookupTest {

    @Test
    void visibleTemplateIsActive() {
        ButtonElement template = template(ButtonElement.TemplateSharing.BUTTONS, false, true);

        assertSame(template, ButtonElement.findTopActiveTemplateElement(List.of(template), false));
    }

    @Test
    void hiddenTemplateThatSharesVisibilityStaysActive() {
        ButtonElement template = template(ButtonElement.TemplateSharing.BUTTONS, true, false);
        assertFalse(template.shouldRender());

        assertSame(template, ButtonElement.findTopActiveTemplateElement(List.of(template), false));
    }

    @Test
    void hiddenSliderTemplateThatSharesVisibilityStaysActive() {
        ButtonElement template = template(ButtonElement.TemplateSharing.SLIDERS, true, false);

        assertSame(template, ButtonElement.findTopActiveTemplateElement(List.of(template), true));
    }

    @Test
    void hiddenTemplateThatSharesVisibilityKeepsPriorityOverLowerTemplates() {
        ButtonElement hiddenTemplate = template(ButtonElement.TemplateSharing.BUTTONS, true, false);
        ButtonElement visibleTemplate = template(ButtonElement.TemplateSharing.BUTTONS, false, true);

        assertSame(hiddenTemplate, ButtonElement.findTopActiveTemplateElement(List.of(hiddenTemplate, visibleTemplate), false));
    }

    @Test
    void hiddenTemplateWithoutSharedVisibilityIsSkipped() {
        ButtonElement hiddenTemplate = template(ButtonElement.TemplateSharing.BUTTONS, false, false);
        ButtonElement visibleTemplate = template(ButtonElement.TemplateSharing.BUTTONS, false, true);

        assertNull(ButtonElement.findTopActiveTemplateElement(List.of(hiddenTemplate), false));
        assertSame(visibleTemplate, ButtonElement.findTopActiveTemplateElement(List.of(hiddenTemplate, visibleTemplate), false));
    }

    @Test
    void hiddenTemplateThatSharesVisibilityOnlyAppliesToItsWidgetType() {
        ButtonElement buttonTemplate = template(ButtonElement.TemplateSharing.BUTTONS, true, false);
        ButtonElement sliderTemplate = template(ButtonElement.TemplateSharing.SLIDERS, true, false);

        assertNull(ButtonElement.findTopActiveTemplateElement(List.of(buttonTemplate), true));
        assertNull(ButtonElement.findTopActiveTemplateElement(List.of(sliderTemplate), false));
        assertSame(sliderTemplate, ButtonElement.findTopActiveTemplateElement(List.of(buttonTemplate, sliderTemplate), true));
    }

    @Test
    void elementsThatAreNoTemplatesAreIgnored() {
        ButtonElement button = new ButtonElement(new ButtonElementBuilder());
        button.templateApplyVisibility = true;
        button.visible = false;
        List<AbstractElement> elements = List.of(button);

        assertNull(ButtonElement.findTopActiveTemplateElement(elements, false));
        assertNull(ButtonElement.findTopActiveTemplateElement(List.of(), false));
    }

    private static ButtonElement template(ButtonElement.TemplateSharing shareWith, boolean shareVisibility, boolean visible) {
        ButtonElement template = new ButtonElement(new ButtonElementBuilder());
        template.isTemplate = true;
        template.templateShareWith = shareWith;
        template.templateApplyVisibility = shareVisibility;
        template.visible = visible;
        return template;
    }

}
