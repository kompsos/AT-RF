package kompsos.atrf.vm;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GpuTest {
    /** Two pictures between two updates: the update has to cover what changed in both of them, in any order. */
    @Test
    void nothingGetsLostBetweenPictures() {
        for (int[] rows : new int[][]{{100, 20}, {20, 100}}) {
            final Gpu gpu = Gpu.of(Part.MVIDIBLOC_LCD);
            gpu.draw(new byte[]{'G', 'V'});
            gpu.poll();
            for (int row : rows) gpu.draw(ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN).put((byte) 'F').put((byte) 15)
                    .putShort((short) row).putShort((short) row).putShort((short) 30).putShort((short) 10).put((byte) 'V').array());
            final Gpu.Frame frame = gpu.poll();
            assertEquals("20 20 110 90", frame.x() + " " + frame.y() + " " + frame.w() + " " + frame.h());
        }
    }
}
