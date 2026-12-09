package com.termux.app.theme.sora;

import android.app.Activity;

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
import io.github.rosemoe.sora.langs.textmate.YummyTextMateAnalyzerSupport;
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry;
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry;
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry;
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel;
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver;
import io.github.rosemoe.sora.text.ContentLine;
import io.github.rosemoe.sora.widget.CodeEditor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** Validates individual and combined TextMate font-style flags through real Sora spans. */
@RunWith(RobolectricTestRunner.class)
public class SoraTextMateFontStyleCombinationRuntimeTest {

    @Test
    public void fontStylesApplyIndividuallyAndTogetherWithoutLeakingOrChangingBaseScheme()
        throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FileProviderRegistry.getInstance().addFileProvider(
            new AssetsFileResolver(activity.getAssets()));

        String baseThemeJson = new AssetThemeResourceReader(activity.getAssets())
            .readUtf8("textmate/yummy-dark.json");
        String baseRegistryName = "yummy-step64-base";
        IThemeSource baseSource = IThemeSource.fromInputStream(
            new ByteArrayInputStream(baseThemeJson.getBytes(StandardCharsets.UTF_8)),
            "yummy-step64-base.json", null);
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
        YummyTextMateAnalyzerSupport.install(language);
        editor.setText("if\n\"yummy\"\n// line comment\n/* block comment */\n42\ninstanceof");
        editor.setEditorLanguage(language);

        try {
            JSONArray rules = new JSONArray()
                .put(tokenRule("keyword.control", "#FF3366", "bold"))
                .put(tokenRule("string.quoted.double", "#33AA66", "italic"))
                .put(tokenRule("comment.line", "#6699FF", "underline"))
                .put(tokenRule("comment.block", "#CC8844", "strikethrough"))
                .put(tokenRule("constant.numeric", "#9966CC",
                    "bold italic underline strikethrough"));
            ResolvedEditorTheme importedTheme = new ResolvedEditorTheme(
                "step64-font-style-combinations",
                "Step 64 Font Style Combinations",
                ThemeAppearance.DARK,
                rules,
                null,
                null,
                null
            );
            new SoraEditorThemeApplier().apply(editor, importedTheme, null, baseThemeJson);

            Span bold = firstSpan(language, "if", "bold keyword");
            assertTrue("Bold flag must reach the Sora span", TextStyle.isBold(bold.getStyle()));
            assertFalse("Bold-only token must not become italic",
                TextStyle.isItalics(bold.getStyle()));
            assertFalse("Bold-only token must not become strikethrough",
                TextStyle.isStrikeThrough(bold.getStyle()));
            assertEquals("Bold token foreground must remain theme-controlled",
                0xFFFF3366, colorScheme.getColor(bold.getForegroundColorId()));

            Span italic = firstSpan(language, "\"yummy\"", "italic string");
            assertTrue("Italic flag must reach the Sora span",
                TextStyle.isItalics(italic.getStyle()));
            assertFalse("Italic-only token must not become bold",
                TextStyle.isBold(italic.getStyle()));
            assertFalse("Italic-only token must not become strikethrough",
                TextStyle.isStrikeThrough(italic.getStyle()));
            assertEquals("Italic token foreground must remain theme-controlled",
                0xFF33AA66, colorScheme.getColor(italic.getForegroundColorId()));

            Span underline = firstSpan(language, "// line comment", "underline line comment");
            assertTrue("Underline extension must be retained for underline-only token",
                underline.getUnderlineColor() != null);
            assertFalse("Underline-only token must not become bold",
                TextStyle.isBold(underline.getStyle()));
            assertFalse("Underline-only token must not become italic",
                TextStyle.isItalics(underline.getStyle()));
            assertFalse("Underline-only token must not become strikethrough",
                TextStyle.isStrikeThrough(underline.getStyle()));

            Span strike = firstSpan(language, "/* block comment */", "strikethrough block comment");
            assertTrue("Strikethrough flag must reach the Sora span",
                TextStyle.isStrikeThrough(strike.getStyle()));
            assertFalse("Strikethrough-only token must not become bold",
                TextStyle.isBold(strike.getStyle()));
            assertFalse("Strikethrough-only token must not become italic",
                TextStyle.isItalics(strike.getStyle()));

            Span combined = firstSpan(language, "42", "combined font styles number");
            assertTrue("Combined style must preserve bold", TextStyle.isBold(combined.getStyle()));
            assertTrue("Combined style must preserve italic", TextStyle.isItalics(combined.getStyle()));
            assertTrue("Combined style must preserve strikethrough",
                TextStyle.isStrikeThrough(combined.getStyle()));
            assertTrue("Combined style must preserve underline extension",
                combined.getUnderlineColor() != null);
            assertEquals("Combined token foreground must remain theme-controlled",
                0xFF9966CC, colorScheme.getColor(combined.getForegroundColorId()));

            Span unmatched = firstSpan(language, "instanceof", "unmatched sibling keyword");
            assertFalse("Unmatched token must not inherit bold", TextStyle.isBold(unmatched.getStyle()));
            assertFalse("Unmatched token must not inherit italic", TextStyle.isItalics(unmatched.getStyle()));
            assertFalse("Unmatched token must not inherit strikethrough",
                TextStyle.isStrikeThrough(unmatched.getStyle()));
            assertSame("Applying syntax styles must preserve the editor color scheme identity",
                colorScheme, editor.getColorScheme());

            assertTrue("Returning to Yummy base theme must succeed",
                registry.setTheme(baseRegistryName));
            Span restoredKeyword = firstSpan(language, "if", "restored base keyword");
            Span restoredString = firstSpan(language, "\"yummy\"", "restored base string");
            Span restoredNumber = firstSpan(language, "42", "restored base number");
            assertFalse("Base keyword must not retain imported bold",
                TextStyle.isBold(restoredKeyword.getStyle()));
            assertFalse("Base string must not retain imported italic",
                TextStyle.isItalics(restoredString.getStyle()));
            assertFalse("Base number must not retain imported strikethrough",
                TextStyle.isStrikeThrough(restoredNumber.getStyle()));
            assertSame("Base restoration must preserve color scheme identity",
                colorScheme, editor.getColorScheme());
        } finally {
            registry.setTheme(baseRegistryName);
            activity.finish();
        }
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
