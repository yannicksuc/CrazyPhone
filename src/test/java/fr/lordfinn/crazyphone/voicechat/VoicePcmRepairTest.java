package fr.lordfinn.crazyphone.voicechat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The OpenAL capture glitch VoicePcmRepair rebuilds (see its doc comment): every 480 samples one sample is lost
 * (0 or full scale) and its value lands on the next one. A clean signal must come out untouched.
 */
class VoicePcmRepairTest {
    private static short[] sine(int count, double amplitude) {
        short[] s = new short[count];
        for (int i = 0; i < count; i++)
            s[i] = (short) Math.round(amplitude * Math.sin(2 * Math.PI * 440 * i / 48000.0));
        return s;
    }

    private static void injectGlitches(short[] s, short lostValue) {
        for (int i = 480; i + 1 < s.length; i += 480) {
            s[i + 1] = (short) (s[i] + s[i + 1]);
            s[i] = lostValue;
        }
    }

    private static int maxError(short[] a, short[] b) {
        int max = 0;
        for (int i = 0; i < a.length; i++)
            max = Math.max(max, Math.abs(a[i] - b[i]));
        return max;
    }

    @Test
    void cleanSignalIsUntouched() {
        short[] clean = sine(48000, 12000);
        short[] copy = clean.clone();
        assertEquals(0, VoicePcmRepair.repair(copy, copy.length));
        assertArrayEquals(clean, copy);
    }

    @Test
    void fullScaleGlitchesAreRebuilt() {
        short[] clean = sine(48000, 6000);
        short[] damaged = clean.clone();
        injectGlitches(damaged, Short.MIN_VALUE);
        assertEquals(99, VoicePcmRepair.repair(damaged, damaged.length));
        assertTrue(maxError(clean, damaged) < 200, "rebuilt samples stay close to the original wave");
    }

    @Test
    void zeroedGlitchesAreRebuilt() {
        short[] clean = sine(48000, 9000);
        short[] damaged = clean.clone();
        injectGlitches(damaged, (short) 0);
        VoicePcmRepair.repair(damaged, damaged.length);
        // Near the sine's zero crossings the lost sample is ~0 anyway and the doubling is tiny: nothing audible
        // to repair there, so only the loud spots must be fixed.
        assertTrue(maxError(clean, damaged) < 3500, "no loud click left");
    }

    @Test
    void littleEndianBytesRoundTrip() {
        short[] clean = sine(4800, 5000);
        short[] damaged = clean.clone();
        injectGlitches(damaged, Short.MIN_VALUE);
        byte[] pcm = new byte[damaged.length * 2];
        for (int i = 0; i < damaged.length; i++) {
            pcm[2 * i] = (byte) (damaged[i] & 0xFF);
            pcm[2 * i + 1] = (byte) ((damaged[i] >> 8) & 0xFF);
        }
        assertEquals(9, VoicePcmRepair.repairLittleEndian(pcm));
        for (int i = 0; i < clean.length; i++) {
            short s = (short) ((pcm[2 * i + 1] << 8) | (pcm[2 * i] & 0xFF));
            assertTrue(Math.abs(s - clean[i]) < 200);
        }
    }
}
