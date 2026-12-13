package fr.lordfinn.crazyphone.voicechat;

/**
 * Removes the periodic clicks some OpenAL Soft builds put into microphone captures.
 *
 * Measured on a real recording (26.2 Fabric, 2026-12-11) and reproduced outside the game with the exact
 * OpenAL Minecraft 26.2 ships (LWJGL 3.4.1): at device packet boundaries (every 480 samples, 10 ms at 48 kHz)
 * one sample is lost - replaced by 0 or by full scale (-32768 / 32767) - and its value is added to the next
 * sample, which comes out roughly doubled. Played back, that is a click 100 times a second: the crackle
 * heard on voice messages. The older OpenAL of LWJGL 3.3.3 (1.20.x / 1.21.x) captured the same microphone
 * cleanly, hence "only on some versions". It shows up in some capture sessions and not others, whatever the
 * capture format (mono / stereo / float / 44.1 kHz were all tried), so it cannot be avoided by opening the
 * device differently: the damaged pair is rebuilt instead, by linear interpolation between the two sane
 * neighbours. Two samples at 48 kHz are 42 microseconds, nothing audible is lost.
 *
 * Detection only matches that exact signature, never ordinary speech (which at 48 kHz never jumps thousands of
 * levels for a single sample and back): a full-scale sample far from the previous one, or a sample far from
 * both neighbours followed by one closer to twice the local value than to the value itself.
 *
 * Used on the client right after recording, and on the server before playback so messages recorded before
 * this fix stop crackling too.
 */
public final class VoicePcmRepair {
    private static final int FULL_SCALE = 32000;
    private static final int FULL_SCALE_JUMP = 12000;
    private static final int GLITCH_JUMP = 3000;

    private VoicePcmRepair() {
    }

    /** Repairs {@code samples[0..count)} in place, returns how many glitches were rebuilt. */
    public static int repair(short[] samples, int count) {
        int fixed = 0;
        int i = 1;
        while (i < count - 2) {
            int previous = samples[i - 1];
            int current = samples[i];
            int next = samples[i + 1];
            int after = samples[i + 2];
            float predicted = (previous + after) / 2f;
            boolean fullScaleSpike = Math.abs(current) >= FULL_SCALE && Math.abs(current - previous) > FULL_SCALE_JUMP;
            boolean lostThenDoubled = Math.abs(current - previous) > GLITCH_JUMP
                    && Math.abs(current - predicted) > GLITCH_JUMP
                    && Math.abs(next - predicted) > GLITCH_JUMP
                    && Math.abs(next - 2 * predicted) < Math.abs(next - predicted);
            if (fullScaleSpike || lostThenDoubled) {
                samples[i] = (short) Math.round(previous + (after - previous) / 3f);
                samples[i + 1] = (short) Math.round(previous + 2 * (after - previous) / 3f);
                fixed++;
                i += 2;
                continue;
            }
            i++;
        }
        return fixed;
    }

    /** Same, on little-endian 16-bit mono PCM bytes (the recording / storage format). Repairs in place. */
    public static int repairLittleEndian(byte[] pcm) {
        int count = pcm.length / 2;
        if (count < 4)
            return 0;
        short[] samples = new short[count];
        for (int i = 0; i < count; i++)
            samples[i] = (short) ((pcm[2 * i + 1] << 8) | (pcm[2 * i] & 0xFF));
        int fixed = repair(samples, count);
        if (fixed > 0) {
            for (int i = 0; i < count; i++) {
                pcm[2 * i] = (byte) (samples[i] & 0xFF);
                pcm[2 * i + 1] = (byte) ((samples[i] >> 8) & 0xFF);
            }
        }
        return fixed;
    }
}
