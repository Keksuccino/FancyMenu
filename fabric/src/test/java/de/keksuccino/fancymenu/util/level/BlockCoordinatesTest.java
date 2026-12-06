package de.keksuccino.fancymenu.util.level;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Coordinates;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BlockCoordinatesTest {

    private static final Vec3 CENTER_OF_BLOCK = new Vec3(0.5D, 64.5D, 0.5D);

    @Test
    void absoluteCoordinatesIgnoreThePosition() {
        assertEquals(new BlockPos(120, 64, -35), resolve("120 64 -35", new Vec3(10.7D, 64.0D, -3.2D), new Vec2(30.0F, 45.0F)));
    }

    @Test
    void coordinatesCanBeSeparatedByAnyWhitespace() {
        assertEquals(new BlockPos(120, 64, -35), resolve("  120   64\t-35 \n", Vec3.ZERO, Vec2.ZERO));
        assertEquals(new BlockPos(10, 63, -4), resolve(" ~\t~-1   ~ ", new Vec3(10.7D, 64.0D, -3.2D), Vec2.ZERO));
    }

    @Test
    void relativeCoordinatesStartAtThePosition() {
        assertEquals(new BlockPos(10, 63, -4), resolve("~ ~-1 ~", new Vec3(10.7D, 64.0D, -3.2D), new Vec2(30.0F, 45.0F)));
        assertEquals(new BlockPos(1, 70, -1), resolve("~0.5 ~ ~-0.5", new Vec3(0.6D, 70.0D, 0.4D), Vec2.ZERO));
    }

    @Test
    void absoluteAndRelativeCoordinatesCanBeMixed() {
        assertEquals(new BlockPos(5, 4, 3), resolve("5 ~2 ~", new Vec3(1.5D, 2.5D, 3.5D), Vec2.ZERO));
    }

    /**
     * A yaw of 0 faces south (+Z), so left is east (+X). A yaw of 90 faces west (-X). A pitch of -90 looks up and a pitch of 90 looks down.
     */
    @ParameterizedTest
    @CsvSource({
            "^ ^ ^,    0,   0,  0, 64,  0",
            "^ ^ ^1,   0,   0,  0, 64,  1",
            "^1 ^ ^,   0,   0,  1, 64,  0",
            "^-1 ^ ^,  0,   0, -1, 64,  0",
            "^ ^2 ^,   0,   0,  0, 66,  0",
            "^ ^ ^2,   0,  90, -2, 64,  0",
            "^ ^ ^-2,  0, 180,  0, 64,  2",
            "^ ^ ^3, -90,   0,  0, 67,  0",
            "^ ^ ^1,  90,   0,  0, 63,  0"
    })
    void localCoordinatesFollowTheRotation(String input, float xRot, float yRot, int x, int y, int z) {
        assertEquals(new BlockPos(x, y, z), resolve(input, CENTER_OF_BLOCK, new Vec2(xRot, yRot)));
    }

    /**
     * Positions on block borders and right-angle rotations put many results exactly on block borders,
     * where the result only matches vanilla when the math matches it exactly.
     */
    @ParameterizedTest
    @ValueSource(strings = {"~ ~-1 ~", "~0.5 ~ ~-7.25", "-30 ~ 12", "^ ^ ^", "^ ^ ^1", "^1 ^ ^", "^1 ^-2 ^3.5", "^-0.5 ^0.25 ^-16"})
    void resolvesToTheSameBlockAsVanillaCommands(String input) throws CommandSyntaxException {
        BlockCoordinates coordinates = BlockCoordinates.parse(input);
        Coordinates vanillaCoordinates = BlockPosArgument.blockPos().parse(new StringReader(input));
        Random random = new Random(1889L);
        for (int i = 0; i < 2000; i++) {
            boolean onBorders = (i % 2) == 0;
            Vec3 position = onBorders
                    ? new Vec3(random.nextInt(2001) - 1000, random.nextInt(385) - 64, random.nextInt(2001) - 1000)
                    : new Vec3((random.nextDouble() * 2000.0D) - 1000.0D, (random.nextDouble() * 384.0D) - 64.0D, (random.nextDouble() * 2000.0D) - 1000.0D);
            Vec2 rotation = onBorders
                    ? new Vec2((random.nextInt(3) - 1) * 90.0F, (random.nextInt(8) - 4) * 90.0F)
                    : new Vec2((random.nextFloat() * 180.0F) - 90.0F, (random.nextFloat() * 720.0F) - 360.0F);
            BlockPos expected = vanillaCoordinates.getBlockPos(vanillaPlayerSource(position, rotation));
            assertEquals(expected, coordinates.resolve(position, rotation), () -> "Position " + position + ", rotation " + rotation.x + " " + rotation.y);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "1 2", "~ ~", "1 2 3 4", "1.5 2 3", "+1 2 3", "a b c", "1 2 3x", "~x ~ ~", "~1e5 ~ ~", "~+1 ~ ~", "^ ~ ^", "~ ^ ~", "1 ^ 3", "^ ^ 1", "^x ^ ^"})
    void invalidPositionsThrow(String input) {
        assertThrows(IllegalArgumentException.class, () -> BlockCoordinates.parse(input));
    }

    @NotNull
    private static BlockPos resolve(@NotNull String input, @NotNull Vec3 position, @NotNull Vec2 rotation) {
        return BlockCoordinates.parse(input).resolve(position, rotation);
    }

    /**
     * Vanilla resolves local coordinates from the anchor of the source's entity, which is the feet of a player running a command.
     * The feet are the position of the player, so a source without an entity at the player's position resolves the same way.
     */
    @NotNull
    private static CommandSourceStack vanillaPlayerSource(@NotNull Vec3 position, @NotNull Vec2 rotation) {
        return new CommandSourceStack(CommandSource.NULL, position, rotation, null, PermissionSet.NO_PERMISSIONS, "", Component.empty(), null, null);
    }

}
