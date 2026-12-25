package forge.screens.workshop.controllers;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.Timer;
import javax.swing.filechooser.FileNameExtensionFilter;

import forge.ImageCache;
import forge.card.CardRarity;
import forge.game.card.CardView;
import forge.gui.card.CardScriptInfo;
import forge.gui.card.creator.CardDesign;
import forge.gui.card.creator.CustomCards;
import forge.gui.framework.ICDoc;
import forge.item.PaperCard;
import forge.screens.deckeditor.CDeckEditorUI;
import forge.screens.deckeditor.controllers.CEditorConstructed;
import forge.screens.match.controllers.CDetailPicture;
import forge.screens.workshop.views.VCardDesigner;
import forge.screens.workshop.views.VWorkshopCatalog;
import forge.toolbox.FOptionPane;
import forge.toolbox.imaging.FCardImageRenderer;


/**
 * Controls the "card designer" panel in the workshop UI.
 *
 * <br><br><i>(C at beginning of class name denotes a control class.)</i>
 *
 */
public enum CCardDesigner implements ICDoc {
    /** */
    SINGLETON_INSTANCE;

    /** The shape of the picture on a card, width by height. */
    private static final float ART_RATIO = 1.37f;
    private static final int ART_WIDTH = 1096;

    private final VCardDesigner view = VCardDesigner.SINGLETON_INSTANCE;
    /** The preview is drawn once typing pauses, since drawing a card takes a moment. */
    private final Timer previewTimer = new Timer(200, e -> updatePreview());

    /** The card on the form, or null when a real card or nothing is picked. */
    private CardDesign design;
    /** The name it was last saved under; null for a card that hasn't been saved. */
    private String savedName;
    private CardRarity rarity = CardRarity.Rare;
    private String artist = "";
    private BufferedImage art;
    private boolean artChanged;
    private boolean dirty;
    private CardDesign.Script script;
    private PaperCard selected;

    CCardDesigner() {
        previewTimer.setRepeats(false);
        view.getBtnNewCard().setCommand((Runnable) this::newCard);
        view.getBtnCopyCard().setCommand((Runnable) this::copyCard);
        view.getBtnSaveCard().setCommand((Runnable) CCardScript.SINGLETON_INSTANCE::saveChanges);
        view.getBtnDeleteCard().setCommand((Runnable) this::deleteCard);
    }

    /** Whether the form is showing a card of the player's own. */
    public boolean isActive() {
        return design != null;
    }

    public boolean hasChanges() {
        return design != null && dirty;
    }

    public String getCardName() {
        return design == null || design.cleanName().isEmpty() ? "your new card" : design.cleanName();
    }

    public CardRarity getRarity() {
        return rarity;
    }

    public void setRarity(final CardRarity rarity0) {
        rarity = rarity0;
        designChanged();
    }

    public String getArtist() {
        return artist;
    }

    public void setArtist(final String artist0) {
        artist = artist0.replace("@", "").trim();
        designChanged();
    }

    public boolean hasArt() {
        return art != null;
    }

    /** A card was picked in the catalog. One of the player's own opens on the form. */
    void cardSelected(final PaperCard card) {
        selected = card;
        design = null;
        savedName = null;
        art = null;
        artist = "";
        dirty = false;
        artChanged = false;
        if (card != null && card.getRules().isCustom()) {
            try {
                final String text = CustomCards.readScript(card.getName());
                if (text != null) {
                    design = CardDesign.fromScript(text);
                    savedName = card.getName();
                    rarity = card.getRarity();
                    artist = card.getArtist() == null ? "" : card.getArtist();
                    final Path file = CustomCards.artFile(savedName);
                    art = Files.exists(file) ? ImageIO.read(file.toFile()) : null;
                }
            } catch (final IOException e) {
                FOptionPane.showErrorDialog("This card's file couldn't be read: " + e.getMessage());
            }
        }
        view.getForm().show(design);
        if (design != null) {
            script = design.toScript();
            CCardScript.SINGLETON_INSTANCE.setDesignerText(script.text());
        }
        updateStatus();
    }

    private void start(final CardDesign design0) {
        design = design0;
        savedName = null;
        rarity = CardRarity.Rare;
        artist = "";
        art = null;
        artChanged = false;
        CCardScript.SINGLETON_INSTANCE.designerOpened();
        view.getForm().show(design);
        designChanged();
    }

    private void newCard() {
        if (!CCardScript.SINGLETON_INSTANCE.canSwitchAway(true)) {
            return;
        }
        final CardDesign d = new CardDesign();
        d.types.add("Creature");
        d.manaCost = "2";
        d.power = "2";
        d.toughness = "2";
        start(d);
    }

    private void copyCard() {
        if (selected == null || !CCardScript.SINGLETON_INSTANCE.canSwitchAway(true)) {
            return;
        }
        final CardScriptInfo info = CardScriptInfo.getScriptFor(selected.getRules());
        String text = info == null ? null : info.getText();
        try {
            if (selected.getRules().isCustom()) {
                text = CustomCards.readScript(selected.getName());
            }
        } catch (final IOException e) {
            text = null;
        }
        if (text == null) {
            FOptionPane.showErrorDialog("The script for " + selected.getName() + " couldn't be found, so there is nothing to copy.");
            return;
        }
        final CardRarity was = selected.getRarity();
        final CardDesign d = CardDesign.fromScript(text);
        d.name = "My " + d.name;
        start(d);
        if (List.of(CardRarity.FILTER_OPTIONS).contains(was)) {
            rarity = was;
            view.getForm().show(design);
        }
    }

    private void deleteCard() {
        if (savedName == null) {
            return;
        }
        if (!FOptionPane.showConfirmDialog("Delete " + savedName + "? Its file is removed for good, and decks that use it will be missing a card.",
                "Delete card", "Delete", "Keep it", false)) {
            return;
        }
        try {
            CustomCards.delete(savedName);
        } catch (final IOException e) {
            FOptionPane.showErrorDialog("The card's file couldn't be deleted: " + e.getMessage());
            return;
        }
        dirty = false;
        ImageCache.clear();
        CCardScript.SINGLETON_INSTANCE.forgetCard();
        cardSelected(null);
        CCardScript.SINGLETON_INSTANCE.setDesignerText("");
        VWorkshopCatalog.SINGLETON_INSTANCE.refreshCards(null);
        refreshDeckEditor();
    }

    /** Something on the form changed. */
    public void designChanged() {
        if (design == null) {
            return;
        }
        dirty = true;
        script = design.toScript();
        CCardScript.SINGLETON_INSTANCE.setDesignerText(script.text());
        updateStatus();
    }

    /** The script was edited by hand: read it back onto the form. */
    void scriptEdited(final String text) {
        if (design == null || text.equals(script.text())) {
            return;
        }
        design = CardDesign.fromScript(text);
        view.getForm().show(design);
        designChanged();
    }

    private List<String> problems() {
        final List<String> problems = design.check();
        return problems.isEmpty() ? CustomCards.check(script.text()) : problems;
    }

    private void updateStatus() {
        previewTimer.restart();
        view.getBtnCopyCard().setEnabled(selected != null);
        view.getBtnDeleteCard().setEnabled(savedName != null);
        view.getBtnSaveCard().setEnabled(CCardScript.SINGLETON_INSTANCE.hasChanges());
        CCardScript.SINGLETON_INSTANCE.updateTab();
        if (design == null) {
            view.setStatus("", true);
            return;
        }
        final List<String> problems = design.check();
        if (!problems.isEmpty()) {
            view.setStatus(problems.get(0) + (problems.size() == 1 ? "" : "  (and " + (problems.size() - 1) + " more)"), false);
        } else {
            view.setStatus(dirty ? "Ready to save." : "Saved. It's in the deck editor like any other card.", true);
        }
    }

    private void updatePreview() {
        if (design == null) {
            return;
        }
        final List<String> problems = design.check();
        if (problems.isEmpty()) {
            final List<String> found = problems();
            if (!found.isEmpty()) {
                view.setStatus(found.get(0), false);
            }
        }
        final CDetailPicture picture = VWorkshopCatalog.SINGLETON_INSTANCE.getCDetailPicture();
        try {
            final CardView card = CustomCards.preview(script.text().replaceFirst("^Name:\\s*\n", "Name:New card\n"), rarity);
            picture.showCard(card, false);
            final BufferedImage image = new BufferedImage(732, 1020, BufferedImage.TYPE_INT_ARGB);
            final Graphics2D g = image.createGraphics();
            FCardImageRenderer.drawCardImage(g, card, false, image.getWidth(), image.getHeight(), art, ImageCache.customCredit(art, artist));
            g.dispose();
            picture.getCPicture().getView().getPnlPicture().setItem(image);
            picture.getCPicture().getView().getPnlPicture().repaint();
        } catch (final RuntimeException e) {
            // half-typed script: keep showing the last card that could be drawn
            if (problems.isEmpty()) {
                view.setStatus("Forge can't draw this card yet: " + e.getMessage(), false);
            }
        }
    }

    boolean save() {
        final List<String> problems = problems();
        if (!problems.isEmpty()) {
            FOptionPane.showErrorDialog(String.join("\n\n", problems), "Not ready to save yet");
            return false;
        }
        final String name = design.cleanName();
        if (!name.equals(savedName) && CustomCards.exists(name)
                && !FOptionPane.showConfirmDialog("You already have a card called " + name + ". Replace it?", "Replace card", "Replace", "Go back", false)) {
            return false;
        }
        final PaperCard card;
        try {
            card = CustomCards.save(script.text(), script.tokens(), rarity, artist);
            final Path file = CustomCards.artFile(name);
            if (art == null) {
                Files.deleteIfExists(file);
            } else if (artChanged || !name.equals(savedName)) {
                Files.createDirectories(file.getParent());
                writeJpeg(art, file.toFile());
            }
        } catch (final IOException | RuntimeException e) {
            FOptionPane.showErrorDialog("The card couldn't be saved: " + e.getMessage());
            return false;
        }
        savedName = name;
        selected = card;
        dirty = false;
        artChanged = false;
        ImageCache.clear();
        CCardScript.SINGLETON_INSTANCE.designerSaved(card);
        VWorkshopCatalog.SINGLETON_INSTANCE.refreshCards(card);
        refreshDeckEditor();
        updateStatus();
        return true;
    }

    /** A deck editor that is already open made its card list before this card existed. */
    private static void refreshDeckEditor() {
        if (CDeckEditorUI.SINGLETON_INSTANCE.getCurrentEditorController() instanceof CEditorConstructed editor) {
            editor.refreshCards();
        }
    }

    public void removeArt() {
        art = null;
        artChanged = true;
        view.getForm().show(design);
        designChanged();
    }

    public void chooseArt() {
        final JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose a picture");
        chooser.setFileFilter(new FileNameExtensionFilter("Pictures (jpg, png, gif, bmp)", "jpg", "jpeg", "png", "gif", "bmp"));
        if (chooser.showOpenDialog(JOptionPane.getRootFrame()) == JFileChooser.APPROVE_OPTION) {
            setArt(chooser.getSelectedFile());
        }
    }

    void setArt(final File file) {
        BufferedImage picked = null;
        try {
            picked = ImageIO.read(file);
        } catch (final IOException ignored) {
            // reported below, the same as a file that isn't a picture
        }
        if (picked == null) {
            FOptionPane.showErrorDialog(file.getName() + " couldn't be opened as a picture. Try a JPG or PNG.");
            return;
        }
        art = fitToCard(picked);
        artChanged = true;
        view.getForm().show(design);
        designChanged();
    }

    /** Crops the middle of a picture to the shape of a card's picture box, and shrinks it if it's huge. */
    private static BufferedImage fitToCard(final BufferedImage from) {
        int w = from.getWidth();
        int h = from.getHeight();
        if ((float) w / h > ART_RATIO) {
            w = Math.max(1, Math.round(h * ART_RATIO));
        } else {
            h = Math.max(1, Math.round(w / ART_RATIO));
        }
        final int x = (from.getWidth() - w) / 2;
        final int y = (from.getHeight() - h) / 2;
        final int outW = Math.min(ART_WIDTH, w);
        final int outH = Math.max(1, Math.round(outW / ART_RATIO));
        BufferedImage current = from.getSubimage(x, y, w, h);
        // halving in steps keeps a big photo from turning grainy
        while (current.getWidth() / 2 > outW) {
            current = scaled(current, current.getWidth() / 2, current.getHeight() / 2);
        }
        return scaled(current, outW, outH);
    }

    private static BufferedImage scaled(final BufferedImage from, final int w, final int h) {
        final BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(from, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    private static void writeJpeg(final BufferedImage image, final File file) throws IOException {
        final ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        Files.deleteIfExists(file.toPath());
        try (ImageOutputStream out = ImageIO.createImageOutputStream(file)) {
            final ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.93f);
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
    }

    //========== Overridden methods

    @Override
    public void register() {
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.ICDoc#initialize()
     */
    @Override
    public void initialize() {
    }

    /* (non-Javadoc)
     * @see forge.gui.framework.ICDoc#update()
     */
    @Override
    public void update() {
    }
}
