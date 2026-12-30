package forge.card;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.Texture.TextureFilter;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.GdxRuntimeException;

import forge.Forge;
import forge.ImageKeys;
import forge.assets.FImageComplex;
import forge.assets.FTextureRegionImage;
import forge.gui.card.creator.CustomCards;

/** The pictures the player chose for their own cards. Those cards have no scan, so the frame is drawn around the picture. */
public final class CustomCardArt {
    private static final String CUSTOM_SET = "|" + CardEdition.CUSTOM_CODE;
    private static final int MAX_LOADED = 40;

    /** By card name. A card without a picture is in here too, with null, so its file isn't looked for in every frame. */
    private static final Map<String, FImageComplex> loaded = new HashMap<>();
    private static boolean previewing;
    private static FImageComplex preview;

    private CustomCardArt() { }

    /** The picture of one of the player's own cards, or null when it has none or it isn't one of them. */
    public static FImageComplex get(final String imageKey) {
        if (imageKey == null || !imageKey.startsWith(ImageKeys.CARD_PREFIX) || !imageKey.contains(CUSTOM_SET)) {
            return null;
        }
        if (previewing) { // there is nothing on disk to look for yet
            return preview == null ? CardImageRenderer.forgeArt : preview;
        }
        final String name = imageKey.substring(ImageKeys.CARD_PREFIX.length(), imageKey.indexOf('|'));
        if (loaded.containsKey(name)) {
            return loaded.get(name);
        }
        if (loaded.size() >= MAX_LOADED) {
            clear();
        }
        final File file = CustomCards.artFile(name).toFile();
        final FImageComplex art = file.exists() ? load(file) : null;
        loaded.put(name, art);
        return art;
    }

    /** Reads a picture, or gives null when the file isn't one. Has to be called while the screen can be drawn to. */
    public static FImageComplex load(final File file) {
        try {
            final Texture texture = new Texture(Gdx.files.absolute(file.getAbsolutePath()), true);
            texture.setFilter(TextureFilter.MipMapLinearLinear, TextureFilter.Linear);
            return new FTextureRegionImage(new TextureRegion(texture));
        } catch (final GdxRuntimeException e) {
            System.err.println("Could not read card picture " + file + ": " + e.getMessage());
            return null;
        }
    }

    /** Draws a card that is still being made with the picture it has so far, which may be null. */
    public static void drawWith(final FImageComplex art, final Runnable draw) {
        previewing = true;
        preview = art;
        try {
            draw.run();
        } finally {
            previewing = false;
            preview = null;
        }
    }

    /** Forgets every picture, after one was changed. They are read again when they are next shown. */
    public static void clear() {
        final Map<String, FImageComplex> old = new HashMap<>(loaded);
        loaded.clear();
        // something drawn earlier in this frame may still need them
        Gdx.app.postRunnable(() -> old.values().forEach(CustomCardArt::dispose));
        if (Forge.getAssets() != null) {
            CardRenderer.clearcardArtCache();
        }
    }

    public static void dispose(final FImageComplex art) {
        if (art != null) {
            art.getTexture().dispose();
        }
    }
}
