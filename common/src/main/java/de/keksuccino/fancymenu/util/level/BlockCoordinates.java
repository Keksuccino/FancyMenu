package de.keksuccino.fancymenu.util.level;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

/**
 * A block position written like in commands: absolute ({@code 120 64 -35}), relative to a position ({@code ~ ~-1 ~})
 * or local to a position and rotation ({@code ^ ^ ^1}).<br><br>
 *
 * Vanilla's {@code BlockPosArgument} parses the same syntax, but its {@code Coordinates} only resolve against a server-side {@code CommandSourceStack}.
 * This class follows the parsing rules of {@code WorldCoordinate#parseInt} and {@code LocalCoordinates#parse}, and the math of
 * {@code WorldCoordinates#getPosition} and {@code LocalCoordinates#getPosition}, so a position resolves to the same block as in a command
 * run by a player. Keep it in sync with these vanilla classes.<br><br>
 *
 * Unlike vanilla, the three coordinates can be separated by any amount of whitespace.
 */
public final class BlockCoordinates {

    private static final char RELATIVE_PREFIX = '~';
    private static final char LOCAL_PREFIX = '^';
    // Same value as the float constant vanilla uses in LocalCoordinates
    private static final float DEGREES_TO_RADIANS = (float) (Math.PI / 180.0);

    private final boolean local;
    // The x, y and z coordinates, or the left, up and forwards distances of local coordinates
    private final Coordinate first;
    private final Coordinate second;
    private final Coordinate third;

    private BlockCoordinates(boolean local, @NotNull Coordinate first, @NotNull Coordinate second, @NotNull Coordinate third) {
        this.local = local;
        this.first = first;
        this.second = second;
        this.third = third;
    }

    /**
     * @throws IllegalArgumentException if the input is no valid block position.
     */
    @NotNull
    public static BlockCoordinates parse(@NotNull String input) {
        String[] parts = input.trim().split("\\s+");
        if (parts.length != 3) {
            throw new IllegalArgumentException("Expected 3 coordinates, but got " + (parts[0].isEmpty() ? 0 : parts.length));
        }
        boolean local = parts[0].charAt(0) == LOCAL_PREFIX;
        Coordinate[] coordinates = new Coordinate[3];
        for (int i = 0; i < 3; i++) {
            String part = parts[i];
            char prefix = part.charAt(0);
            if ((prefix == LOCAL_PREFIX) != local) {
                throw new IllegalArgumentException("Local coordinates (^) can't get mixed with other coordinates");
            }
            boolean relative = local || (prefix == RELATIVE_PREFIX);
            coordinates[i] = new Coordinate(relative, parseNumber(relative ? part.substring(1) : part, relative));
        }
        return new BlockCoordinates(local, coordinates[0], coordinates[1], coordinates[2]);
    }

    /**
     * Mirrors {@code WorldCoordinate#parseInt} and {@code LocalCoordinates#readDouble}: relative and local offsets are decimals and default to 0,
     * absolute coordinates are whole numbers.
     */
    private static double parseNumber(@NotNull String number, boolean offset) {
        if (offset && number.isEmpty()) return 0.0D;
        StringReader reader = new StringReader(number);
        try {
            double value = offset ? reader.readDouble() : reader.readInt();
            if (reader.canRead()) {
                throw new IllegalArgumentException("Invalid number: " + number);
            }
            return value;
        } catch (CommandSyntaxException ex) {
            throw new IllegalArgumentException("Invalid number: " + number, ex);
        }
    }

    /**
     * Resolves the coordinates the same way as vanilla resolves them for a command run by a player,
     * so relative and local coordinates start at the feet of the player.
     *
     * @param position The position relative and local coordinates start at.
     * @param rotation The rotation local coordinates are oriented by, with the x rotation (pitch) as x and the y rotation (yaw) as y.
     */
    @NotNull
    public BlockPos resolve(@NotNull Vec3 position, @NotNull Vec2 rotation) {
        if (!this.local) {
            return new BlockPos(Mth.floor(this.first.get(position.x)), Mth.floor(this.second.get(position.y)), Mth.floor(this.third.get(position.z)));
        }
        float yCos = Mth.cos((rotation.y + 90.0F) * DEGREES_TO_RADIANS);
        float ySin = Mth.sin((rotation.y + 90.0F) * DEGREES_TO_RADIANS);
        float xCos = Mth.cos(-rotation.x * DEGREES_TO_RADIANS);
        float xSin = Mth.sin(-rotation.x * DEGREES_TO_RADIANS);
        float xCosUp = Mth.cos((-rotation.x + 90.0F) * DEGREES_TO_RADIANS);
        float xSinUp = Mth.sin((-rotation.x + 90.0F) * DEGREES_TO_RADIANS);
        // The products are float multiplications like in vanilla, so the results match vanilla's exactly
        double forwardsX = yCos * xCos;
        double forwardsY = xSin;
        double forwardsZ = ySin * xCos;
        double upX = yCos * xCosUp;
        double upY = xSinUp;
        double upZ = ySin * xCosUp;
        // Left is the negated cross product of forwards and up
        double leftX = -(forwardsY * upZ - forwardsZ * upY);
        double leftY = -(forwardsZ * upX - forwardsX * upZ);
        double leftZ = -(forwardsX * upY - forwardsY * upX);
        double left = this.first.value();
        double up = this.second.value();
        double forwards = this.third.value();
        double x = position.x + (forwardsX * forwards + upX * up + leftX * left);
        double y = position.y + (forwardsY * forwards + upY * up + leftY * left);
        double z = position.z + (forwardsZ * forwards + upZ * up + leftZ * left);
        return new BlockPos(Mth.floor(x), Mth.floor(y), Mth.floor(z));
    }

    private record Coordinate(boolean relative, double value) {

        private double get(double origin) {
            return this.relative ? (this.value + origin) : this.value;
        }

    }

}
