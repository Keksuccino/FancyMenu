package de.keksuccino.fancymenu.util.video.av1;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

/**
 * Reads and writes several bytes of a byte array at once, as one number with the first byte in its lowest bits. That's how the decoder works with 8, 4 or 2 pixels at the same time.<br>
 * All accesses check the bounds of the array. Results always need a cast to the exact type, like {@code (long) LONGS.get(array, index)}, because Java takes the type of the access from it.
 */
public final class ByteAccess {

    public static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    public static final VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);
    public static final VarHandle SHORTS = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.LITTLE_ENDIAN);

    private ByteAccess() {
    }

}
