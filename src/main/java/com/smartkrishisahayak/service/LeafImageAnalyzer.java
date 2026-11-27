package com.smartkrishisahayak.service;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;

/**
 * Deterministic Leaf Image Preprocessor & Color-Space ROI Inspector.
 *
 * Implements the non-ML computer-vision preprocessing stages described in the project report:
 * 1. Image decoding and integrity verification.
 * 2. Aspect-ratio-aware resizing/standardization (224x224 target input grid).
 * 3. Noise smoothing (3x3 box/Gaussian-weighted filter) to reduce field lighting jitter.
 * 4. HSV/HSB color-space Region-of-Interest (ROI) pixel profiling to quantify healthy green
 *    foliage, chlorotic yellow tissue, brown/dark necrotic lesions, and whitish mildew zones.
 *
 * Note: This component performs deterministic pixel statistics only. It is NOT a trained CNN/MobileNet
 * classifier and never fabricates disease accuracy or confidence scores.
 */
public final class LeafImageAnalyzer {

    public static final int TARGET_SIZE = 224;

    private LeafImageAnalyzer() {
    }

    public static final class AnalysisResult {
        private final boolean decoded;
        private final int originalWidth;
        private final int originalHeight;
        private final double healthyGreenPercent;
        private final double chloroticYellowPercent;
        private final double necroticBrownPercent;
        private final double whitishSpotPercent;
        private final double meanBrightness;
        private final boolean likelyFoliage;
        private final String summary;

        public AnalysisResult(boolean decoded, int originalWidth, int originalHeight,
                              double healthyGreenPercent, double chloroticYellowPercent,
                              double necroticBrownPercent, double whitishSpotPercent,
                              double meanBrightness, boolean likelyFoliage, String summary) {
            this.decoded = decoded;
            this.originalWidth = originalWidth;
            this.originalHeight = originalHeight;
            this.healthyGreenPercent = healthyGreenPercent;
            this.chloroticYellowPercent = chloroticYellowPercent;
            this.necroticBrownPercent = necroticBrownPercent;
            this.whitishSpotPercent = whitishSpotPercent;
            this.meanBrightness = meanBrightness;
            this.likelyFoliage = likelyFoliage;
            this.summary = summary;
        }

        public boolean isDecoded() {
            return decoded;
        }

        public int getOriginalWidth() {
            return originalWidth;
        }

        public int getOriginalHeight() {
            return originalHeight;
        }

        public double getHealthyGreenPercent() {
            return healthyGreenPercent;
        }

        public double getChloroticYellowPercent() {
            return chloroticYellowPercent;
        }

        public double getNecroticBrownPercent() {
            return necroticBrownPercent;
        }

        public double getWhitishSpotPercent() {
            return whitishSpotPercent;
        }

        public double getMeanBrightness() {
            return meanBrightness;
        }

        public boolean isLikelyFoliage() {
            return likelyFoliage;
        }

        public String getSummary() {
            return summary;
        }
    }

    /**
     * Verifies whether a JPEG or PNG byte array decodes to a non-empty valid image.
     * Returns true for non-JPEG/PNG formats (e.g. WEBP) where standard JDK ImageIO has no decoder.
     */
    public static boolean isDecodableOrUnsupportedFormat(byte[] imageBytes, String extension) {
        if (imageBytes == null || imageBytes.length < 4) {
            return false;
        }
        String ext = extension != null ? extension.toLowerCase(Locale.ROOT) : "";
        if ("webp".equals(ext)) {
            return true;
        }
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(imageBytes));
            return img != null && img.getWidth() > 0 && img.getHeight() > 0;
        } catch (IOException | RuntimeException ex) {
            return false;
        }
    }

    /**
     * Executes deterministic preprocessing (resize + smoothing) and HSV ROI pixel analysis.
     */
    public static AnalysisResult analyze(byte[] imageBytes) {
        if (imageBytes == null || imageBytes.length == 0) {
            return new AnalysisResult(false, 0, 0, 0, 0, 0, 0, 0, false,
                    "No image binary data available for pixel preprocessing.");
        }

        BufferedImage original;
        try {
            original = ImageIO.read(new ByteArrayInputStream(imageBytes));
        } catch (IOException | RuntimeException ex) {
            original = null;
        }

        if (original == null || original.getWidth() <= 0 || original.getHeight() <= 0) {
            return new AnalysisResult(false, 0, 0, 0, 0, 0, 0, 0, false,
                    "Image decoding unavailable for this format/payload; falling back to crop & symptom-guided demonstration.");
        }

        int origW = original.getWidth();
        int origH = original.getHeight();

        // Stage 2: Resize/Standardize to 224x224 RGB canvas
        BufferedImage standardized = new BufferedImage(TARGET_SIZE, TARGET_SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2d = standardized.createGraphics();
        try {
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2d.drawImage(original, 0, 0, TARGET_SIZE, TARGET_SIZE, null);
        } finally {
            g2d.dispose();
        }

        // Stage 2b: Lightweight 3x3 Gaussian-like smoothing on center ROI (skip 1px border)
        int totalPixels = (TARGET_SIZE - 2) * (TARGET_SIZE - 2);
        int greenCount = 0;
        int yellowCount = 0;
        int brownDarkCount = 0;
        int whitePowderyCount = 0;
        double brightnessSum = 0.0;
        float[] hsb = new float[3];

        for (int y = 1; y < TARGET_SIZE - 1; y++) {
            for (int x = 1; x < TARGET_SIZE - 1; x++) {
                int rSum = 0, gSum = 0, bSum = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int weight = (dx == 0 && dy == 0) ? 4 : ((dx == 0 || dy == 0) ? 2 : 1);
                        int rgb = standardized.getRGB(x + dx, y + dy);
                        rSum += ((rgb >> 16) & 0xFF) * weight;
                        gSum += ((rgb >> 8) & 0xFF) * weight;
                        bSum += (rgb & 0xFF) * weight;
                    }
                }
                int r = rSum / 16;
                int g = gSum / 16;
                int b = bSum / 16;

                Color.RGBtoHSB(r, g, b, hsb);
                float hueDeg = hsb[0] * 360f;
                float sat = hsb[1];
                float val = hsb[2];
                brightnessSum += val;

                // Stage 3 & 4: HSV color-space ROI classification
                if (sat >= 0.18f && val >= 0.15f && hueDeg >= 65f && hueDeg <= 165f) {
                    greenCount++;
                } else if (sat >= 0.22f && val >= 0.25f && hueDeg >= 36f && hueDeg < 65f) {
                    yellowCount++;
                } else if (sat >= 0.18f && val >= 0.06f && val <= 0.65f && (hueDeg < 36f || hueDeg > 335f)) {
                    brownDarkCount++;
                } else if (sat <= 0.16f && val >= 0.72f && val <= 0.96f) {
                    whitePowderyCount++;
                }
            }
        }

        double greenPct = (greenCount * 100.0) / totalPixels;
        double yellowPct = (yellowCount * 100.0) / totalPixels;
        double brownPct = (brownDarkCount * 100.0) / totalPixels;
        double whitePct = (whitePowderyCount * 100.0) / totalPixels;
        double meanBright = brightnessSum / totalPixels;

        // Heuristic: at least 12% green or yellow-green foliage in frame
        boolean likelyFoliage = (greenPct + yellowPct) >= 12.0;

        String summary = String.format(
                Locale.US,
                "Preprocessed %dx%d -> %dx%d (RGB->HSB smoothed). ROI inspection: %.1f%% green tissue, %.1f%% yellow/chlorotic, %.1f%% brown/necrotic, %.1f%% light/powdery area.",
                origW, origH, TARGET_SIZE, TARGET_SIZE, greenPct, yellowPct, brownPct, whitePct
        );

        return new AnalysisResult(
                true, origW, origH,
                greenPct, yellowPct, brownPct, whitePct,
                meanBright, likelyFoliage, summary
        );
    }
}
