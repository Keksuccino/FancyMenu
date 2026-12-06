package de.keksuccino.fancymenu.customization.element.elements.jsonmodel;

import net.minecraft.client.resources.model.cuboid.ItemModelGenerator;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonModelElementParentChainTest {

    private static final Identifier SWORD = Identifier.withDefaultNamespace("item/diamond_sword");
    private static final Identifier HANDHELD = Identifier.withDefaultNamespace("item/handheld");
    private static final Identifier GENERATED = Identifier.withDefaultNamespace("item/generated");

    @Test
    void onlyTheItemGeneratorOfTheBuiltinParentsContinuesTheChain() {
        assertAll(() -> assertFalse(JsonModelElement.isTerminalParent(ItemModelGenerator.GENERATED_ITEM_MODEL_ID)), () -> assertTrue(JsonModelElement.isTerminalParent(Identifier.withDefaultNamespace("builtin/entity"))), () -> assertFalse(JsonModelElement.isTerminalParent(GENERATED)), () -> assertFalse(JsonModelElement.isTerminalParent(Identifier.withDefaultNamespace("block/cube"))));
    }

    @Test
    void flatItemModelChainEndsAtTheItemGenerator() {
        // The parents of vanilla's flat item models: item/diamond_sword -> item/handheld -> item/generated -> builtin/generated
        Map<Identifier, Identifier> parents = Map.of(SWORD, HANDHELD, HANDHELD, GENERATED, GENERATED, ItemModelGenerator.GENERATED_ITEM_MODEL_ID);

        ModelParentChainResolver.Resolution<Identifier, Identifier> resolution = new ModelParentChainResolver<Identifier, Identifier>().resolve(SWORD, parents::get, identifier -> identifier, JsonModelElement::isTerminalParent);

        assertAll(() -> assertEquals(ModelParentChainResolver.Status.COMPLETE, resolution.status()), () -> assertEquals(List.of(SWORD, HANDHELD, GENERATED, ItemModelGenerator.GENERATED_ITEM_MODEL_ID), resolution.chain()));
    }

}
