package forge.screens.match.views;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

import forge.ai.politics.TableSigns.Mood;
import forge.ai.politics.TableSigns.Sign;

/** Draws how an AI player feels about the person at the screen: a small round face, with a blue ring while there is peace. */
final class MoodFace {
    private static final Color INK = new Color(30, 30, 30);
    private static final Color PEACE = new Color(70, 160, 255);

    private MoodFace() {
    }

    static void paint(final Graphics2D g0, final Sign sign, final double x, final double y, final double size) {
        final Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        final double ring = Math.max(1.5, size / 9);
        g.setColor(sign.peace() ? PEACE : INK);
        g.fill(new Ellipse2D.Double(x, y, size, size));
        g.setColor(switch (sign.mood()) {
            case ANGRY -> new Color(235, 70, 60);
            case ANNOYED -> new Color(255, 165, 50);
            case NEUTRAL -> new Color(240, 215, 110);
            case FRIENDLY -> new Color(110, 210, 100);
        });
        g.fill(new Ellipse2D.Double(x + ring, y + ring, size - 2 * ring, size - 2 * ring));
        g.setColor(INK);
        final double eye = size * 0.12;
        g.fill(new Ellipse2D.Double(x + size * 0.34 - eye / 2, y + size * 0.42 - eye / 2, eye, eye));
        g.fill(new Ellipse2D.Double(x + size * 0.66 - eye / 2, y + size * 0.42 - eye / 2, eye, eye));
        g.setStroke(new BasicStroke((float) Math.max(1, size * 0.075), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        // how far the middle of the mouth hangs below its corners
        final double curve = sign.mood() == Mood.FRIENDLY ? 0.2 : sign.mood() == Mood.NEUTRAL ? 0 : sign.mood() == Mood.ANNOYED ? -0.12 : -0.2;
        final double corner = y + size * (0.66 - curve / 3);
        final Path2D mouth = new Path2D.Double();
        mouth.moveTo(x + size * 0.32, corner);
        mouth.quadTo(x + size * 0.5, corner + size * curve, x + size * 0.68, corner);
        g.draw(mouth);
        if (sign.mood() == Mood.ANGRY) {
            final Path2D brows = new Path2D.Double();
            brows.moveTo(x + size * 0.24, y + size * 0.26);
            brows.lineTo(x + size * 0.44, y + size * 0.34);
            brows.moveTo(x + size * 0.76, y + size * 0.26);
            brows.lineTo(x + size * 0.56, y + size * 0.34);
            g.draw(brows);
        }
        g.dispose();
    }

    /** They did something to you that you have not said anything about: a red mark, click to answer. */
    static void paintMark(final Graphics2D g0, final double x, final double y, final double size) {
        final Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(INK);
        g.fill(new Ellipse2D.Double(x, y, size, size));
        g.setColor(Color.WHITE);
        final double ring = Math.max(1, size / 12);
        g.fill(new Ellipse2D.Double(x + ring, y + ring, size - 2 * ring, size - 2 * ring));
        g.setColor(new Color(215, 40, 40));
        final double bar = size * 0.17;
        g.fill(new RoundRectangle2D.Double(x + size / 2 - bar / 2, y + size * 0.2, bar, size * 0.36, bar, bar));
        g.fill(new Ellipse2D.Double(x + size / 2 - bar * 0.6, y + size * 0.64, bar * 1.2, bar * 1.2));
        g.dispose();
    }
}
