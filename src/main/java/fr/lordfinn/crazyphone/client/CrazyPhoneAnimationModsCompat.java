package fr.lordfinn.crazyphone.client;

import java.lang.reflect.Method;
import java.util.function.Function;

import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps CrazyPhone's own player poses (presenting a photo while crouching, the selfie arm and head) on screen
 * when a player animation mod is installed.
 *
 * Entity Model Features (EMF, what Fresh Animations and FA+Player run on) animates the player model on its
 * own, at render time, AFTER PlayerModel#setupAnim - so whatever pose CrazyPhone applied there was simply
 * overwritten: arms back at the sides while presenting, Fresh Animations' crouch instead of the presenting
 * pose, and the selfie arm (and the stick drawn in that hand) no longer pointing at the selfie camera.
 * EMF already solves this exact problem for emote mods (Emotecraft, Essential): a pause condition makes it
 * skip its custom animations for that entity, leaving the vanilla setupAnim pose - here, ours. CrazyPhone
 * registers one through EMF's public API (EMFAnimationApi#registerPauseCondition), true only while that
 * player is presenting or framing a selfie, so Fresh Animations keeps working the rest of the time.
 *
 * Reflection only: EMF is optional and not a build dependency of any of the 10 targets. Every failure
 * (EMF absent, API renamed, exception inside the condition) is caught - a compatibility hook must never
 * crash or break rendering, at worst it does nothing.
 *
 * Not Enough Animations is handled separately, by giving the PlayerModel pose mixins a higher priority so
 * they run after its own setupAnim RETURN injections (see PlayerModelPresentPoseMixin).
 */
public final class CrazyPhoneAnimationModsCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("crazyphone");
    private static final String EMF_API = "traben.entity_model_features.EMFAnimationApi";

    private static boolean registered;
    private static boolean conditionFailed;

    private CrazyPhoneAnimationModsCompat() {
    }

    /** Idempotent, cheap after the first call. Called from the pose checks every player render goes through. */
    public static void ensureRegistered() {
        if (registered)
            return;
        registered = true;
        Class<?> api;
        try {
            api = Class.forName(EMF_API);
        } catch (Throwable notInstalled) {
            return;
        }
        try {
            Method register = api.getMethod("registerPauseCondition", Function.class);
            Function<Object, Boolean> condition = CrazyPhoneAnimationModsCompat::shouldPauseEmf;
            register.invoke(null, condition);
            LOGGER.info("[CrazyPhone] Entity Model Features detected: its animations pause while a player presents a photo or takes a selfie");
        } catch (Throwable t) {
            LOGGER.warn("[CrazyPhone] Entity Model Features detected but its pause API could not be used, phone poses may be overridden", t);
        }
    }

    // EMF calls this for every animated entity, every frame: no allocation, and never throws.
    static boolean shouldPauseEmf(Object emfEntity) {
        if (conditionFailed || !(emfEntity instanceof LivingEntity entity))
            return false;
        try {
            return CrazyPhonePresentPose.isPresenting(entity) || CrazyPhoneSelfiePose.isSelfieFraming(entity);
        } catch (Throwable t) {
            conditionFailed = true;
            LOGGER.warn("[CrazyPhone] Entity Model Features pause condition failed, disabled for this session", t);
            return false;
        }
    }
}
