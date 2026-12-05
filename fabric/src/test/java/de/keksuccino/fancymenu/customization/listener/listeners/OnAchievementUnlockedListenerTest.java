package de.keksuccino.fancymenu.customization.listener.listeners;

import de.keksuccino.fancymenu.customization.listener.AbstractListener;
import de.keksuccino.fancymenu.customization.listener.ListenerInstance;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OnAchievementUnlockedListenerTest {

    private static final ResourceLocation ACHIEVEMENT_ID = ResourceLocation.parse("minecraft:story/mine_diamond");

    @BeforeAll
    static void bootStrapMinecraftRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void unlockMapsAchievementToRuntimeVariables() {
        OnAchievementUnlockedListener listener = new OnAchievementUnlockedListener();
        ListenerInstance instance = listener.createFreshInstance();
        instance.registerSelfToParent();

        listener.onAchievementUnlocked(ACHIEVEMENT_ID, display(Items.DIAMOND, "Diamonds!", "Acquire diamonds", AdvancementType.TASK));

        assertEquals("minecraft:story/mine_diamond", variable(instance, "achievement_key"));
        assertEquals("Diamonds!", variable(instance, "achievement_label"));
        assertEquals("Acquire diamonds", variable(instance, "achievement_description"));
        assertEquals("minecraft:diamond", variable(instance, "achievement_icon_item_key"));
        assertEquals("advancement", variable(instance, "achievement_type"));
    }

    @Test
    void achievementTypesMapToDocumentedNames() {
        OnAchievementUnlockedListener listener = new OnAchievementUnlockedListener();
        ListenerInstance instance = listener.createFreshInstance();
        instance.registerSelfToParent();

        for (Map.Entry<AdvancementType, String> expected : Map.of(AdvancementType.TASK, "advancement", AdvancementType.GOAL, "goal", AdvancementType.CHALLENGE, "challenge").entrySet()) {
            listener.onAchievementUnlocked(ACHIEVEMENT_ID, display(Items.ELYTRA, "Title", "Description", expected.getKey()));
            assertEquals(expected.getValue(), variable(instance, "achievement_type"));
            assertEquals("minecraft:elytra", variable(instance, "achievement_icon_item_key"));
        }
    }

    @Test
    void unlockWithoutListeningInstancesIsIgnored() {
        OnAchievementUnlockedListener listener = new OnAchievementUnlockedListener();

        listener.onAchievementUnlocked(ACHIEVEMENT_ID, display(Items.DIAMOND, "Diamonds!", "Acquire diamonds", AdvancementType.TASK));
        ListenerInstance instance = listener.createFreshInstance();
        instance.registerSelfToParent();

        for (AbstractListener.CustomVariable customVariable : listener.getCustomVariables()) {
            assertEquals("", variable(instance, customVariable.name()));
        }
    }

    private static DisplayInfo display(ItemLike icon, String title, String description, AdvancementType type) {
        return Advancement.Builder.advancement().display(icon, Component.literal(title), Component.literal(description), null, type, true, true, false).build(ACHIEVEMENT_ID).value().display().orElseThrow();
    }

    private static String variable(ListenerInstance instance, String name) {
        return instance.getActionScript().getValuePlaceholders().get(name).get();
    }

}
