/*
 * Forge: Play Magic: the Gathering.
 * Copyright (C) 2011  Forge Team
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package forge.gui.card;

import com.google.common.io.ByteStreams;

import forge.card.CardRules;
import forge.localinstance.properties.ForgeConstants;
import forge.util.FileUtil;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class CardScriptInfo {
    private String text;
    private final File file;

    public CardScriptInfo(final String text0, final File file0) {
        text = text0;
        file = file0;
    }

    public String getText() {
        return text;
    }

    public File getFile() {
        return file;
    }

    public boolean canEdit() {
        return file != null;
    }

    public boolean trySetText(final String text0) {
        if (file == null) { return false; }

        try (PrintWriter p = new PrintWriter(file)) {
            p.print(text0);
            if (!text0.endsWith(("\n"))){
                p.print("\n");
            }

            text = text0;
            return true;
        }
        catch (final Exception ex) {
            System.err.println("Problem writing file - " + file);
            ex.printStackTrace();
            return false;
        }
    }

    private static Map<String, CardScriptInfo> allScripts = new ConcurrentHashMap<>();
    public static CardScriptInfo getScriptFor(final String name) {
        CardScriptInfo script = allScripts.get(name);
        if (script == null) { //attempt to load script if not previously loaded
            final String filename = fileNameOf(name);
            String[] folders = {
                ForgeConstants.CARD_DATA_DIR + File.separator + String.valueOf(filename.charAt(0)),
                ForgeConstants.CARD_DATA_DIR + File.separator + "upcoming",
                ForgeConstants.USER_CUSTOM_CARDS_DIR + File.separator + String.valueOf(filename.charAt(0)),
                ForgeConstants.USER_CUSTOM_CARDS_DIR,
            };

            for (String folder : folders) {
               final File file = new File(folder + File.separator + filename);
               if (file.exists()) {
                   script = new CardScriptInfo(FileUtil.readFileToString(file), file);
                   allScripts.put(name, script);
                   break;
               }
            }
        }
        return script;
    }

    /** The script a card was loaded from, wherever that was: a file of its own, or the zip file a release keeps its cards in. */
    public static CardScriptInfo getScriptFor(final CardRules rules) {
        final CardScriptInfo script = getScriptFor(rules.getNormalizedName());
        if (script != null || rules.getPath() == null) {
            return script;
        }
        final File file = new File(rules.getPath());
        final String text = file.isFile() ? FileUtil.readFileToString(file) : readFromZip(rules.getPath());
        if (text == null) {
            return null;
        }
        // one inside the zip can be shown and copied, but not changed
        final CardScriptInfo found = new CardScriptInfo(text.replace("\r", ""), file.isFile() ? file : null);
        allScripts.put(rules.getNormalizedName(), found);
        return found;
    }

    private static String readFromZip(final String path) {
        final File zipFile = new File(ForgeConstants.CARD_DATA_DIR, "cardsfolder.zip");
        if (!zipFile.exists()) {
            return null;
        }
        try (ZipFile zip = new ZipFile(zipFile)) {
            final ZipEntry entry = zip.getEntry(path);
            if (entry != null) {
                try (InputStream in = zip.getInputStream(entry)) {
                    return new String(ByteStreams.toByteArray(in), StandardCharsets.UTF_8);
                }
            }
        } catch (final IOException ex) {
            System.err.println("Problem reading " + zipFile + ": " + ex.getMessage());
        }
        return null;
    }

    private static String fileNameOf(final String name) {
        return name.toLowerCase().replaceAll("[^-a-z0-9_\\s]","").replaceAll("[-\\s]","_").replaceAll("__","_") + ".txt";
    }

    /** Reads the script again next time, after it was changed somewhere else. */
    public static void forget(final String name) {
        if (name != null) {
            allScripts.remove(name);
        }
    }
}
