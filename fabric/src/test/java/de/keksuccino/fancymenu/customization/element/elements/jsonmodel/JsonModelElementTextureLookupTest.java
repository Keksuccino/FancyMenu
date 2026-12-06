package de.keksuccino.fancymenu.customization.element.elements.jsonmodel;

import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonModelElementTextureLookupTest {

    private static final Identifier TEXTURE = Identifier.withDefaultNamespace("item/diamond_sword");

    @Test
    void texturesOfModelFilesGetLookedUpOnTheItemsAtlasFirstAndThenOnTheBlocksAtlas() {
        List<Material> lookup = JsonModelElement.lookupMaterials(new Material(ModelManager.BLOCK_OR_ITEM, TEXTURE));

        assertEquals(List.of(new Material(TextureAtlas.LOCATION_ITEMS, TEXTURE), new Material(TextureAtlas.LOCATION_BLOCKS, TEXTURE)), lookup);
    }

    @Test
    void materialsOfARealAtlasStayOnTheirAtlas() {
        Material blockMaterial = new Material(TextureAtlas.LOCATION_BLOCKS, TEXTURE);

        assertEquals(List.of(blockMaterial), JsonModelElement.lookupMaterials(blockMaterial));
    }

}
