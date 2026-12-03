package fr.lordfinn.crazyphone.client;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.player.Player;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * A synthetic Player built purely for a 3D preview (never actually simulated by a server - see
 * CrazyPhoneContactInfoScreenScreen and CrazyPhoneInCallScreenScreen) never gets its
 * DATA_PLAYER_MODE_CUSTOMISATION entity data set. Player itself defines that field to default to
 * {@code (byte) 0}, meaning every optional skin layer (jacket, sleeves, pants legs, hat, cape) starts OFF -
 * for a REAL player this comes from their own client options synced on join, but a fake preview entity never
 * goes through that. The visible symptom is a skin that renders as if every layer checkbox in Options > Skin
 * Customization were unticked: base layer only, no jacket/pants/sleeve overlay, reading as "naked" even for
 * a skin whose outer layer is what actually draws its clothes. DATA_PLAYER_MODE_CUSTOMISATION is protected in
 * vanilla's Player class, so this reaches it via reflection rather than needing a mixin just to widen one
 * field's visibility.
 */
public final class FakePlayerPreview {
    private static final Logger LOGGER = LoggerFactory.getLogger("crazyphone");
    private static Field modeCustomisationField;
    private static boolean lookupFailed;

    private FakePlayerPreview() {
    }

    /** Steve (index 0) and Alex (index 1) UUIDs for the default preview, found once. */
    private static final UUID[] DEFAULT_PREVIEW_UUIDS = new UUID[2];

    /**
     * UUID of the default preview player (contact info screen before a number is found): an account that does not
     * exist, whose vanilla default skin is Steve ({@code alex} false) or Alex. The preview used to borrow the REAL
     * Mojang accounts named "Steve" and "Alex", so every mod that dresses a player from its UUID (Figura avatars,
     * capes...) dressed the preview with whatever those two strangers had uploaded (issue #6). These are
     * name-based (version 3) UUIDs, a kind Mojang never gives to an account (real ones are version 4), so nothing
     * can ever be attached to them. The game picks the default skin from the UUID's hash, the same way from 1.20.1 to
     * 26.x (javap-checked): 18 skins, hash mod 18, slim Alex = 0, wide Steve = 15. The bench checks the result.
     */
    public static synchronized UUID defaultPreviewUuid(boolean alex) {
        int slot = alex ? 1 : 0;
        if (DEFAULT_PREVIEW_UUIDS[slot] == null) {
            for (int i = 0; DEFAULT_PREVIEW_UUIDS[slot] == null; i++) {
                UUID id = UUID.nameUUIDFromBytes(("crazyphone:preview:" + i).getBytes(StandardCharsets.UTF_8));
                int hash = id.hashCode();
                if (Math.floorMod(hash, 18) == (alex ? 0 : 15))
                    DEFAULT_PREVIEW_UUIDS[slot] = id;
            }
        }
        return DEFAULT_PREVIEW_UUIDS[slot];
    }

    // 26.2 made Entity#getId() throw ("Tried to access entity ID before ID assignment") while the id is still
    // 0, and its ItemModelResolver#updateForLiving now reads that id for every held/worn item - so drawing a
    // fake preview player (never added to a real server, so never given an id) crashed the client the moment
    // the contact info or call screen rendered it. Every fake preview goes through showAllSkinLayers, so the
    // id is handed out there: negative, counting down, so it can never collide with a real (positive)
    // server-assigned entity id.
    private static int nextPreviewId = -1_000_000;

    private static void assignPreviewId(Player player) {
        //? if >=26.2 {
        /*player.setId(nextPreviewId--);
        *///?}
    }

    @SuppressWarnings("unchecked")
    public static void showAllSkinLayers(Player player) {
        assignPreviewId(player);
        try {
            if (modeCustomisationField == null && !lookupFailed) {
                // Walks up from Player: 1.21.9+ moved this field to Player's new Avatar superclass (shared with
                // mannequins), so Player.class.getDeclaredField alone threw NoSuchFieldException there.
                for (Class<?> type = Player.class; type != null && modeCustomisationField == null; type = type.getSuperclass()) {
                    try {
                        modeCustomisationField = type.getDeclaredField("DATA_PLAYER_MODE_CUSTOMISATION");
                    } catch (NoSuchFieldException ignored) {
                    }
                }
                if (modeCustomisationField == null)
                    throw new NoSuchFieldException("DATA_PLAYER_MODE_CUSTOMISATION");
                modeCustomisationField.setAccessible(true);
            }
            if (modeCustomisationField == null)
                return;
            EntityDataAccessor<Byte> accessor = (EntityDataAccessor<Byte>) modeCustomisationField.get(null);
            player.getEntityData().set(accessor, (byte) 0x7F);
        } catch (ReflectiveOperationException e) {
            lookupFailed = true;
            LOGGER.error("Failed to enable all skin layers on a fake preview player - it will render with default layers hidden", e);
        }
    }
}
