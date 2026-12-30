package forge.screens.creator;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.TimeUtils;

import forge.Forge;
import forge.Graphics;
import forge.assets.FImageComplex;
import forge.assets.FSkinFont;
import forge.card.CardImageRenderer;
import forge.card.CardRarity;
import forge.card.CardRenderer.CardStackPosition;
import forge.card.CustomCardArt;
import forge.game.card.CardView;
import forge.game.keyword.Keyword;
import forge.gui.FThreads;
import forge.gui.card.CardScriptInfo;
import forge.gui.card.creator.AbilityDesign;
import forge.gui.card.creator.CardDesign;
import forge.gui.card.creator.CustomCards;
import forge.gui.card.creator.KeywordChoice;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;
import forge.screens.FScreen;
import forge.screens.creator.FormParts.Box;
import forge.screens.creator.FormParts.CardBeside;
import forge.screens.creator.FormParts.Flow;
import forge.screens.creator.FormParts.Form;
import forge.toolbox.FButton;
import forge.toolbox.FDisplayObject;
import forge.toolbox.FOptionPane;
import forge.toolbox.FOverlay;
import forge.toolbox.FTextArea;
import forge.toolbox.FTextField;
import forge.toolbox.GuiChoose;

/** Makes or changes one of the player's own cards. The form is rebuilt whenever a choice changes which boxes are needed. */
final class CardDesignerScreen extends FScreen {
    /** The shape of the picture on a card, width by height. */
    private static final float ART_RATIO = 1.37f;
    private static final int ART_WIDTH = 1096;
    private static final long PREVIEW_DELAY = 250;

    private record Rarity(CardRarity value) {
        @Override
        public String toString() {
            return value.getLongName();
        }
    }
    private static final List<Rarity> RARITIES = Arrays.stream(CardRarity.FILTER_OPTIONS).map(Rarity::new).collect(Collectors.toList());
    private static final List<String> TYPES = List.of("Creature", "Artifact", "Enchantment", "Land", "Instant", "Sorcery", "Planeswalker");

    private final CardDesign design;
    /** The name it was last saved under; null for a card that hasn't been saved. */
    private String savedName;
    private CardRarity rarity;
    private String artist = "";
    /** The picture, which is a file of its own until the card is saved. */
    private File artFile;
    private FImageComplex art;
    private boolean artChanged;
    private boolean dirty;

    private CardDesign.Script script;
    private CardView view;
    /** The card is drawn once typing pauses, since putting it together takes a moment. */
    private long previewDue;

    private final Form form = add(new Form());
    private final FTextArea lblStatus = add(FormParts.note(""));
    private final FButton btnSee = add(new FButton("See card", e -> showLarge()));
    private final FButton btnSave = add(new FButton("Save", e -> save(null)));
    private final List<AbilityBox> abilityBoxes = new ArrayList<>();
    private boolean showScript;

    private CardDesignerScreen(final CardDesign design, final CardRarity rarity, final PaperCard saved) {
        super(saved == null ? "New card" : saved.getName());
        this.design = design;
        this.rarity = Arrays.asList(CardRarity.FILTER_OPTIONS).contains(rarity) ? rarity : CardRarity.Rare;
        if (saved != null) {
            savedName = saved.getName();
            artist = saved.getArtist() == null ? "" : saved.getArtist();
            final File file = CustomCards.artFile(savedName).toFile();
            artFile = file.exists() ? file : null;
        }
        script = design.toScript();
        dirty = saved == null;
        rebuild();
        updatePreview();
    }

    static CardDesignerScreen newCard() {
        final CardDesign d = new CardDesign();
        d.types.add("Creature");
        d.manaCost = "2";
        d.power = "2";
        d.toughness = "2";
        final CardDesignerScreen screen = new CardDesignerScreen(d, CardRarity.Rare, null);
        screen.dirty = false; // nothing to lose yet
        return screen;
    }

    static CardDesignerScreen copyOf(final CardDesign d, final CardRarity rarity) {
        return new CardDesignerScreen(d, rarity, null);
    }

    static CardDesignerScreen edit(final CardDesign d, final PaperCard saved) {
        return new CardDesignerScreen(d, saved.getRarity(), saved);
    }

    //========== Layout

    @Override
    protected void doLayout(final float startY, final float width, final float height) {
        final float gap = FormParts.GAP;
        final float buttonHeight = FormParts.ROW_HEIGHT * 1.15f;
        final float statusHeight = FormParts.FONT.getLineHeight() * 2.2f;
        final float w = (width - 3 * gap) / 2;
        final float buttonTop = height - buttonHeight - gap;
        btnSee.setBounds(gap, buttonTop, w, buttonHeight);
        btnSave.setBounds(2 * gap + w, buttonTop, w, buttonHeight);
        lblStatus.setBounds(gap, buttonTop - statusHeight, width - 2 * gap, statusHeight);
        form.setBounds(0, startY, width, buttonTop - statusHeight - gap - startY);
    }

    @Override
    public void draw(final Graphics g) {
        if (previewDue > 0 && TimeUtils.millis() >= previewDue) {
            updatePreview();
        }
        if (Forge.keyInputAdapter == null) {
            form.setExtraRoom(0);
        }
        super.draw(g);
    }

    /** Scrolls a text field that is being typed in to where the on-screen keyboard doesn't cover it. */
    static void showAboveKeyboard(final FTextField field) {
        if (Forge.getCurrentScreen() instanceof CardDesignerScreen screen) {
            final Form form = screen.form;
            final float top = field.screenPos.y - form.screenPos.y;
            final float wanted = form.getHeight() * 0.12f;
            if (top + field.getHeight() > form.getHeight() * 0.4f) {
                form.setExtraRoom(form.getHeight() * 0.7f);
                form.setScrollTop(form.getScrollTop() + top - wanted);
            }
        }
    }

    //========== The form

    private void rebuild() {
        form.clear();
        abilityBoxes.clear();
        form.add(basics());
        form.add(keywords());
        for (int i = 0; i < design.abilities.size(); i++) {
            final int index = i;
            final AbilityBox a = new AbilityBox(design, design.abilities.get(i), this::designChanged, this::choiceChanged);
            abilityBoxes.add(a);
            form.add(a.build(i + 1, index == 0 ? null : () -> {
                Collections.swap(design.abilities, index, index - 1);
                choiceChanged();
            }, () -> {
                design.abilities.remove(index);
                choiceChanged();
            }));
        }
        form.add(adding());
        form.add(more());
        form.revalidate();
    }

    /** Something was typed or ticked: update the card, but leave the form alone. */
    private void designChanged() {
        dirty = true;
        script = design.toScript();
        previewDue = TimeUtils.millis() + PREVIEW_DELAY;
        updateStatus(design.check());
    }

    /** A choice was made that shows or hides other boxes. */
    private void choiceChanged() {
        // the box that changed is still busy with the tap, so it is replaced only after that
        FThreads.invokeInEdtLater(() -> {
            rebuild();
            designChanged();
        });
    }

    private void retype(final Consumer<String> set, final String value) {
        set.accept(value);
        choiceChanged();
    }

    private Box basics() {
        final Box box = new Box();
        final Flow beside = new Flow();
        FormParts.field(beside, design.name, "Name", 120, true, s -> {
            design.name = s;
            abilityBoxes.forEach(AbilityBox::updateText);
            designChanged();
        });
        final Rarity now = RARITIES.stream().filter(r -> r.value() == rarity).findFirst().orElse(RARITIES.get(0));
        FormParts.combo(beside, RARITIES, now, (Rarity r) -> {
            rarity = r.value();
            choiceChanged();
        });
        if (Forge.getDeviceAdapter().canPickPicture()) {
            FormParts.button(beside, art == null ? "Add a picture" : "Change picture", this::pickPicture);
        }
        if (art != null || artFile != null) {
            FormParts.button(beside, "Remove picture", this::removePicture);
        }
        FormParts.field(beside, artist, "Artist", 80, true, s -> {
            artist = s.replace("@", "").trim();
            designChanged();
        });
        box.add(new CardBeside(new Preview(), beside));

        final Flow mana = new Flow();
        FormParts.text(mana, "Mana cost");
        FormParts.field(mana, design.manaCost, "none", 90, true, s -> {
            design.manaCost = s;
            designChanged();
        });
        box.add(mana);
        final Flow symbols = new Flow();
        for (final String c : new String[] {"W", "U", "B", "R", "G", "C", "X"}) {
            FormParts.symbol(symbols, c, () -> retype(s -> design.manaCost = s, addSymbol(design.manaCost, c)));
        }
        FormParts.button(symbols, "+1", () -> retype(s -> design.manaCost = s, addSymbol(design.manaCost, "1")));
        FormParts.button(symbols, "Clear", () -> retype(s -> design.manaCost = s, ""));
        box.add(symbols);

        final Flow types = new Flow();
        type(types, "Legendary", design.supertypes, false);
        TYPES.forEach(t -> type(types, t, design.types, true));
        types.columns();
        box.add(types);

        final Flow kinds = new Flow();
        final FTextField subtypes = FormParts.field(kinds, design.subtypes, "Subtypes, such as Goblin Warrior", 200, true, s -> { });
        // read once it is all typed, since a vehicle gets boxes for its size
        subtypes.setLiveChangeEvents(false);
        subtypes.setChangedHandler(e -> retype(s -> design.subtypes = s, subtypes.getText()));
        box.add(kinds);

        final Flow stats = new Flow();
        if (design.hasSize()) {
            FormParts.text(stats, "Power");
            stat(stats, design.power, s -> design.power = s);
            FormParts.text(stats, "Toughness");
            stat(stats, design.toughness, s -> design.toughness = s);
        }
        if (design.types.contains("Planeswalker")) {
            FormParts.text(stats, "Loyalty");
            stat(stats, design.loyalty, s -> design.loyalty = s);
        }
        if (stats.getChildCount() > 0) {
            box.add(stats);
        }
        return box;
    }

    private void stat(final Flow to, final String value, final Consumer<String> set) {
        FormParts.field(to, value, "0", 40, true, s -> {
            set.accept(s);
            designChanged();
        }).setAlignment(Align.center);
    }

    /** Adds to the cost the way it is printed: numbers add up, and colors go after them. */
    static String addSymbol(final String cost, final String symbol) {
        final List<String> parts = new ArrayList<>(Arrays.asList(cost.trim().split("\\s+")));
        parts.removeIf(String::isEmpty);
        if ("1".equals(symbol)) {
            for (int i = 0; i < parts.size(); i++) {
                if (parts.get(i).matches("\\d{1,3}")) {
                    parts.set(i, String.valueOf(Integer.parseInt(parts.get(i)) + 1));
                    return String.join(" ", parts);
                }
            }
            parts.add(!parts.isEmpty() && "X".equalsIgnoreCase(parts.get(0)) ? 1 : 0, symbol);
        } else if ("X".equals(symbol)) {
            parts.add(0, symbol);
        } else {
            parts.add(symbol);
        }
        return String.join(" ", parts);
    }

    private void type(final Flow to, final String type, final Set<String> in, final boolean changesForm) {
        FormParts.check(to, type, in.contains(type), v -> {
            if (v) {
                in.add(type);
            } else {
                in.remove(type);
            }
            if (!changesForm) {
                designChanged();
                return;
            }
            if (v && (type.equals("Instant") || type.equals("Sorcery"))) {
                in.retainAll(List.of(type, "Kindred"));
            } else if (v) {
                in.removeAll(List.of("Instant", "Sorcery"));
            }
            choiceChanged();
        });
    }

    private Box keywords() {
        final Box box = new Box();
        box.add(FormParts.heading("Abilities by name"));
        final List<String> others = new ArrayList<>(design.keywords);
        final Flow common = new Flow();
        for (final Keyword k : KeywordChoice.COMMON) {
            final String name = k.toString();
            others.remove(name);
            FormParts.check(common, name, design.keywords.contains(name), v -> {
                design.keywords.remove(name);
                if (v) {
                    final int at = (int) design.keywords.stream().filter(CardDesignerScreen::isCommon).count();
                    design.keywords.add(Math.min(at, design.keywords.size()), name);
                }
                designChanged();
            });
        }
        common.columns();
        box.add(common);

        final Flow more = new Flow();
        final Consumer<String> setOthers = s -> {
            design.keywords.removeIf(k -> !isCommon(k));
            design.keywords.addAll(KeywordChoice.listFromText(s));
        };
        final FTextField typed = FormParts.field(more, KeywordChoice.listToText(others), "Others, such as ward 2, cycling 1 R", 150, true, s -> {
            setOthers.accept(s);
            designChanged();
        });
        final List<KeywordChoice> choices = KeywordChoice.all().stream().filter(k -> !KeywordChoice.COMMON.contains(k.keyword)).collect(Collectors.toList());
        FormParts.button(more, "Browse all…", () -> GuiChoose.oneOrNone("Add an ability", choices, k -> {
            if (k == null) {
                return;
            }
            final String now = typed.getText().trim().replaceFirst(",$", "");
            retype(setOthers, now + (now.isEmpty() ? "" : ", ") + k.getExample());
            FOptionPane.showMessageDialog(k.getHelp(), k.toString());
        }));
        box.add(more);
        return box;
    }

    private static boolean isCommon(final String keyword) {
        return KeywordChoice.COMMON.stream().anyMatch(k -> k.toString().equals(keyword));
    }

    private Box adding() {
        final Box box = new Box();
        box.add(FormParts.heading(design.abilities.isEmpty() ? "What it does" : "Add another ability"));
        final Flow row = new Flow();
        if (design.isSpell()) {
            adder(row, "+ When this spell resolves", AbilityDesign.Kind.SPELL);
        }
        adder(row, "+ When something happens", AbilityDesign.Kind.TRIGGERED);
        adder(row, "+ Pay a cost to use it", AbilityDesign.Kind.ACTIVATED);
        adder(row, "+ Always on", AbilityDesign.Kind.ALWAYS);
        box.add(row);
        return box;
    }

    private void adder(final Flow to, final String label, final AbilityDesign.Kind kind) {
        FormParts.button(to, label, () -> {
            final AbilityDesign a = new AbilityDesign(kind);
            a.usesLoyalty = kind == AbilityDesign.Kind.ACTIVATED && design.types.contains("Planeswalker");
            if (kind == AbilityDesign.Kind.ALWAYS && design.subtypes.toLowerCase(Locale.ROOT).matches(".*(equipment|aura).*")) {
                a.cover = AbilityDesign.Cover.ATTACHED;
            }
            design.abilities.add(a);
            choiceChanged();
        });
    }

    /** Script the boxes don't cover, and getting rid of the card. */
    private Box more() {
        final Box box = new Box();
        final boolean hasScript = !design.extra.isBlank();
        if (hasScript || showScript) {
            box.add(FormParts.heading("Extra Forge script"));
            box.add(FormParts.note("These lines are part of the card too. Lines copied from another card end up here."));
            if (hasScript) {
                final FTextArea lines = new FTextArea(false, design.extra);
                lines.setFont(FSkinFont.get(11));
                box.add(lines);
            }
        }
        final Flow row = new Flow();
        if (hasScript || showScript) {
            FormParts.button(row, "Paste script", () -> Forge.readClipboard(s -> {
                if (s != null && !s.isBlank()) {
                    retype(t -> design.extra = t, (design.extra.isBlank() ? "" : design.extra + "\n") + s.replace("\r", "").strip());
                }
            }));
            if (hasScript) {
                FormParts.button(row, "Copy", () -> Forge.getClipboard().setContents(design.extra));
                FormParts.button(row, "Clear", () -> retype(t -> design.extra = t, ""));
            }
        } else {
            FormParts.button(row, "Advanced: add Forge script", () -> {
                showScript = true;
                FThreads.invokeInEdtLater(this::rebuild);
            });
        }
        if (savedName != null) {
            FormParts.button(row, "Delete this card", this::delete);
        }
        box.add(row);
        return box;
    }

    //========== The card as it is so far

    private void updateStatus(final List<String> problems) {
        if (problems.isEmpty()) {
            lblStatus.setText(dirty ? "Ready to save." : savedName == null ? "" : "Saved. It's in the deck editor like any other card.");
        } else {
            lblStatus.setText(problems.get(0) + (problems.size() == 1 ? "" : "  (and " + (problems.size() - 1) + " more)"));
        }
    }

    private void updatePreview() {
        previewDue = 0;
        if (art == null && artFile != null) {
            art = CustomCardArt.load(artFile);
        }
        final List<String> problems = design.check();
        updateStatus(problems.isEmpty() ? CustomCards.check(script.text()) : problems);
        try {
            view = CustomCards.preview(script.text().replaceFirst("^Name:\\s*\n", "Name:New card\n"), rarity);
        } catch (final RuntimeException e) {
            // half-typed script: keep showing the last card that could be drawn
            if (problems.isEmpty()) {
                lblStatus.setText("Forge can't draw this card yet: " + e.getMessage());
            }
        }
    }

    private void drawCard(final Graphics g, final float x, final float y, final float w, final float h) {
        if (view != null) {
            CustomCardArt.drawWith(art, () -> CardImageRenderer.drawCardImage(g, view, false, x, y, w, h, CardStackPosition.Top, true, false));
        }
    }

    /** The card on the form. Tap it to see it large. */
    private final class Preview extends FDisplayObject {
        @Override
        public boolean tap(final float x, final float y, final int count) {
            showLarge();
            return true;
        }

        @Override
        public void draw(final Graphics g) {
            drawCard(g, 0, 0, getWidth(), getHeight());
        }
    }

    private void showLarge() {
        if (previewDue > 0) {
            updatePreview();
        }
        new FOverlay() {
            @Override
            protected void doLayout(final float width, final float height) {
            }

            @Override
            public boolean tap(final float x, final float y, final int count) {
                hide();
                return true;
            }

            @Override
            protected void drawOverlay(final Graphics g) {
                final float room = 0.94f;
                final float w = Math.min(getWidth() * room, getHeight() * room / FormParts.CARD_SHAPE);
                final float h = w * FormParts.CARD_SHAPE;
                drawCard(g, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h);
            }
        }.show();
    }

    //========== The picture

    private void pickPicture() {
        final File picked = new File(ForgeConstants.CACHE_DIR, "card-creator-" + TimeUtils.millis() + ".jpg");
        Forge.getDeviceAdapter().pickPicture(picked, ART_RATIO, ART_WIDTH, problem -> FThreads.invokeInEdtLater(() -> {
            if (problem == null) {
                setPicture(picked);
            } else if (!problem.isEmpty()) {
                FOptionPane.showErrorDialog("That picture couldn't be used: " + problem);
            }
        }));
    }

    private void removePicture() {
        setPicture(null);
    }

    void setPicture(final File file) {
        dropPicture();
        artFile = file;
        artChanged = true;
        art = file == null ? null : CustomCardArt.load(file);
        choiceChanged();
    }

    /** Lets go of the picture that is shown, and of its file when that was only for this screen. */
    private void dropPicture() {
        final FImageComplex old = art;
        art = null;
        // the frame that is being drawn may still need it
        FThreads.invokeInEdtLater(() -> CustomCardArt.dispose(old));
        if (artChanged && artFile != null && artFile.getName().startsWith("card-creator-")) {
            artFile.delete();
        }
    }

    //========== Saving

    private void save(final Runnable afterwards) {
        final List<String> own = design.check();
        final List<String> problems = own.isEmpty() ? CustomCards.check(script.text()) : own;
        if (!problems.isEmpty()) {
            FOptionPane.showErrorDialog(String.join("\n\n", problems), "Not ready to save yet");
            return;
        }
        final String name = design.cleanName();
        if (!name.equals(savedName) && CustomCards.exists(name)) {
            FOptionPane.showConfirmDialog("You already have a card called " + name + ". Replace it?", "Replace card", "Replace", "Go back", false, yes -> {
                if (yes) {
                    write(name, afterwards);
                }
            });
        } else {
            write(name, afterwards);
        }
    }

    private void write(final String name, final Runnable afterwards) {
        try {
            CustomCards.save(script.text(), script.tokens(), rarity, artist);
            final Path file = CustomCards.artFile(name);
            if (artFile == null) {
                Files.deleteIfExists(file);
            } else if (!artFile.toPath().equals(file)) {
                Files.createDirectories(file.getParent());
                Files.copy(artFile.toPath(), file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (final IOException | RuntimeException e) {
            FOptionPane.showErrorDialog("The card couldn't be saved: " + e.getMessage());
            return;
        }
        savedName = name;
        dirty = false;
        CardScriptInfo.forget(name);
        CustomCardArt.clear();
        setHeaderCaption(name);
        updateStatus(List.of());
        if (afterwards == null) {
            FThreads.invokeInEdtLater(this::rebuild); // it can be deleted from now on
        } else {
            afterwards.run();
        }
    }

    private void delete() {
        FOptionPane.showConfirmDialog("Delete " + savedName + "? Its file is removed for good, and decks that use it will be missing a card.",
                "Delete card", "Delete", "Keep it", false, yes -> {
            if (!yes) {
                return;
            }
            try {
                CustomCards.delete(savedName);
            } catch (final IOException e) {
                FOptionPane.showErrorDialog("The card's file couldn't be deleted: " + e.getMessage());
                return;
            }
            CardScriptInfo.forget(savedName);
            CustomCardArt.clear();
            dirty = false;
            Forge.back();
        });
    }

    @Override
    public void onClose(final Consumer<Boolean> canCloseCallback) {
        if (canCloseCallback == null) { // the app is closing
            return;
        }
        final Runnable close = () -> {
            dropPicture();
            canCloseCallback.accept(true);
        };
        if (!dirty) {
            close.run();
            return;
        }
        final String name = design.cleanName().isEmpty() ? "your new card" : design.cleanName();
        FOptionPane.showOptionDialog("Save " + name + " first?", "Card Creator", FOptionPane.QUESTION_ICON,
            List.of("Save", "Don't save", "Back"), 0, choice -> {
                if (choice == 0) {
                    save(close);
                } else if (choice == 1) {
                    close.run();
                }
            });
    }
}
