package com.termux.app.theme.sora;

import android.app.Activity;
import android.graphics.Color;

import com.termux.app.theme.io.AssetThemeResourceReader;
import com.termux.app.theme.model.ResolvedEditorTheme;
import com.termux.app.theme.model.ThemeAppearance;

import org.eclipse.tm4e.core.registry.IThemeSource;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import io.github.rosemoe.sora.lang.analysis.IncrementalAnalyzeManager;
import io.github.rosemoe.sora.lang.styling.Span;
import io.github.rosemoe.sora.lang.styling.TextStyle;
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme;
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage;
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry;
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry;
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry;
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel;
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver;
import io.github.rosemoe.sora.text.ContentLine;
import io.github.rosemoe.sora.widget.CodeEditor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** Verifies underline and font-style composition obeys TextMate scope specificity. */
@RunWith(RobolectricTestRunner.class)
public class SoraTextMateUnderlineFontStyleSpecificityCompositionRuntimeTest {

    @Test
    public void specificComposedStyleWinsInEitherDeclarationOrderWithoutLeaking()
        throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FileProviderRegistry.getInstance().addFileProvider(
            new AssetsFileResolver(activity.getAssets()));

        String baseThemeJson = new AssetThemeResourceReader(activity.getAssets())
            .readUtf8("textmate/yummy-dark.json");
        String baseRegistryName = "yummy-step60-base";
        IThemeSource baseSource = IThemeSource.fromInputStream(
            new ByteArrayInputStream(baseThemeJson.getBytes(StandardCharsets.UTF_8)),
            "yummy-step60-base.json", null);
        ThemeModel baseModel = new ThemeModel(baseSource, baseRegistryName);
        baseModel.setDark(true);

        ThemeRegistry registry = ThemeRegistry.getInstance();
        registry.loadTheme(baseModel, false);
        assertTrue("Base TextMate theme must activate", registry.setTheme(baseRegistryName));
        GrammarRegistry.getInstance().loadGrammars("textmate/languages.json");

        CodeEditor editor = new CodeEditor(activity);
        TextMateColorScheme colorScheme = TextMateColorScheme.create(registry);
        editor.setColorScheme(colorScheme);
        TextMateLanguage language = TextMateLanguage.create("source.java", true);
        editor.setText("if\ninstanceof");
        editor.setEditorLanguage(language);

        try {
            // The broad selector is deliberately later. The more-specific composed style
            // must retain bold, italic, and underline despite declaration order.
            activateTheme(editor, baseThemeJson, "step60-specific-first",
                new JSONArray()
                    .put(tokenRule("keyword.control", "#FF3366", "bold italic underline"))
                    .put(tokenRule("keyword", "#33AA66", "underline")));
            assertSpecificComposition(language, colorScheme, "specific-first declaration order");
            assertBroadSibling(language, colorScheme, "broad-first sibling after specific-first");

            // Reverse declaration order: the same scope-specific composition must win.
            activateTheme(editor, baseThemeJson, "step60-broad-first",
                new JSONArray()
                    .put(tokenRule("keyword", "#33AA66", "underline"))
                    .put(tokenRule("keyword.control", "#FF3366", "bold italic underline")));
            assertSpecificComposition(language, colorScheme, "broad-first declaration order");
            assertBroadSibling(language, colorScheme, "broad sibling after broad-first");

            assertSame("Theme switching must preserve TextMateColorScheme identity",
                colorScheme, editor.getColorScheme());
            assertTrue("Returning to Yummy base theme must succeed",
                registry.setTheme(baseRegistryName));
            Span restored = firstSpan(language, "if", "restored keyword.control");
            assertFalse("Base keyword must not retain imported bold", TextStyle.isBold(restored.getStyle()));
            assertFalse("Base keyword must not retain imported italic", TextStyle.isItalics(restored.getStyle()));
            assertNull("Base keyword must not retain imported underline", restored.getUnderlineColor());
            assertEquals("Base keyword foreground must be restored", 0xFFC792EA,
                colorScheme.getColor(restored.getForegroundColorId()));
            assertSame("Base restoration must preserve TextMateColorScheme identity",
                colorScheme, editor.getColorScheme());
        } finally {
            registry.setTheme(baseRegistryName);
            activity.finish();
        }
    }

    private static void assertSpecificComposition(
        TextMateLanguage language,
        TextMateColorScheme colorScheme,
        String scenario
    ) {
        Span span = firstSpan(language, "if", scenario);
        assertTrue(scenario + ": specific rule must retain bold", TextStyle.isBold(span.getStyle()));
        assertTrue(scenario + ": specific rule must retain italic", TextStyle.isItalics(span.getStyle()));
        assertNotNull(scenario + ": specific rule must retain underline", span.getUnderlineColor());
        assertEquals(scenario + ": specific foreground must remain correct", Color.parseColor("#FF3366"),
            colorScheme.getColor(span.getForegroundColorId()));
    }

    private static void assertBroadSibling(
        TextMateLanguage language,
        TextMateColorScheme colorScheme,
        String scenario
    ) {
        Span span = firstSpan(language, "instanceof", scenario);
        assertFalse(scenario + ": sibling must not inherit bold", TextStyle.isBold(span.getStyle()));
        assertFalse(scenario + ": sibling must not inherit italic", TextStyle.isItalics(span.getStyle()));
        assertNotNull(scenario + ": sibling must retain broad underline", span.getUnderlineColor());
        assertEquals(scenario + ": broad foreground must remain correct", Color.parseColor("#33AA66"),
            colorScheme.getColor(span.getForegroundColorId()));
    }

    private static void activateTheme(
        CodeEditor editor,
        String baseThemeJson,
        String themeId,
        JSONArray tokenColors
    ) throws Exception {
        ResolvedEditorTheme theme = new ResolvedEditorTheme(
            themeId, themeId, ThemeAppearance.DARK, tokenColors, null, null, null);
        new SoraEditorThemeApplier().apply(editor, theme, null, baseThemeJson);
    }

    private static JSONObject tokenRule(String scope, String foreground, String fontStyle)
        throws Exception {
        return new JSONObject()
            .put("scope", scope)
            .put("settings", new JSONObject()
                .put("foreground", foreground)
                .put("fontStyle", fontStyle));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Span firstSpan(
        TextMateLanguage language,
        String sourceLine,
        String tokenDescription
    ) {
        IncrementalAnalyzeManager analyzer =
            (IncrementalAnalyzeManager) language.getAnalyzeManager();
        IncrementalAnalyzeManager.LineTokenizeResult result = analyzer.tokenizeLine(
            new ContentLine(sourceLine), analyzer.getInitialState(), 0);
        List<Span> spans = result.spans;
        if (spans == null || spans.isEmpty()) {
            throw new AssertionError("TextMate did not produce spans for " + tokenDescription);
        }
        for (Span span : spans) {
            if (span.getColumn() == 0) return span;
            if (span.getColumn() > 0) break;
        }
        throw new AssertionError("TextMate did not produce a span at column 0 for "
            + tokenDescription);
    }
}
