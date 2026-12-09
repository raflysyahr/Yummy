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

/** Verifies TextMate strikethrough flags and VS Code aliases through Sora spans. */
@RunWith(RobolectricTestRunner.class)
public class SoraTextMateStrikethroughFontStyleRuntimeTest {

    @Test
    public void strikethroughAndAliasesApplyWithoutLeakingAndRestoreBaseTheme()
        throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FileProviderRegistry.getInstance().addFileProvider(
            new AssetsFileResolver(activity.getAssets()));

        String baseThemeJson = new AssetThemeResourceReader(activity.getAssets())
            .readUtf8("textmate/yummy-dark.json");
        String baseRegistryName = "yummy-step63-base";
        IThemeSource baseSource = IThemeSource.fromInputStream(
            new ByteArrayInputStream(baseThemeJson.getBytes(StandardCharsets.UTF_8)),
            "yummy-step63-base.json", null);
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
            Span baseKeyword = firstSpan(language, "if", "base keyword");
            Span baseString = firstSpan(language, "\"yummy\"", "base string");
            Span baseLineComment = firstSpan(language, "// line comment", "base line comment");
            Span baseBlockComment = firstSpan(language, "/* block comment */", "base block comment");
            Span baseNumber = firstSpan(language, "42", "base number");
            assertFalse("Base keyword must not be strikethrough",
                TextStyle.isStrikeThrough(baseKeyword.getStyle()));
            assertFalse("Base string must not be strikethrough",
                TextStyle.isStrikeThrough(baseString.getStyle()));
            assertFalse("Base line comment must not be strikethrough",
                TextStyle.isStrikeThrough(baseLineComment.getStyle()));
            assertFalse("Base block comment must not be strikethrough",
                TextStyle.isStrikeThrough(baseBlockComment.getStyle()));
            assertFalse("Base number must not be strikethrough",
                TextStyle.isStrikeThrough(baseNumber.getStyle()));

            JSONArray rules = new JSONArray()
                .put(tokenRule("keyword.control", "#FF3366", "strikethrough"))
                .put(tokenRule("string.quoted.double", "#33AA66", "strike"))
                .put(tokenRule("comment.block", "#6699FF", "line-through"))
                .put(tokenRule("constant.numeric", "#9966CC", "bold strikethrough"));
            ResolvedEditorTheme importedTheme = new ResolvedEditorTheme(
                "step63-strikethrough-font-style",
                "Step 63 Strikethrough Font Style",
                ThemeAppearance.DARK,
                rules,
                null,
                null,
                null
            );
            new SoraEditorThemeApplier().apply(editor, importedTheme, null, baseThemeJson);

            assertStrikethrough(language, colorScheme, "if", "canonical strikethrough");
            assertStrikethrough(language, colorScheme, "\"yummy\"", "strike alias");
            assertStrikethrough(language, colorScheme, "/* block comment */", "line-through alias");

            Span number = firstSpan(language, "42", "combined bold and strikethrough number");
            assertTrue("Canonical strikethrough must compose with bold",
                TextStyle.isStrikeThrough(number.getStyle()));
            assertTrue("Bold must remain when combined with strikethrough",
                TextStyle.isBold(number.getStyle()));
            assertEquals("Number foreground must remain independently theme-controlled",
                0xFF9966CC, colorScheme.getColor(number.getForegroundColorId()));

            Span unmatched = firstSpan(language, "instanceof", "unmatched sibling keyword");
            assertFalse("Unmatched sibling must not receive strikethrough",
                TextStyle.isStrikeThrough(unmatched.getStyle()));
            assertFalse("Unmatched sibling must not receive bold",
                TextStyle.isBold(unmatched.getStyle()));
            assertSame("Strikethrough activation must preserve TextMateColorScheme identity",
                colorScheme, editor.getColorScheme());

            assertTrue("Returning to Yummy base theme must succeed",
                registry.setTheme(baseRegistryName));
            Span restoredKeyword = firstSpan(language, "if", "restored base keyword");
            Span restoredString = firstSpan(language, "\"yummy\"", "restored base string");
            Span restoredBlockComment = firstSpan(
                language, "/* block comment */", "restored base block comment");
            Span restoredNumber = firstSpan(language, "42", "restored base number");
            assertFalse("Base keyword must not retain imported strikethrough",
                TextStyle.isStrikeThrough(restoredKeyword.getStyle()));
            assertFalse("Base string must not retain imported strikethrough",
                TextStyle.isStrikeThrough(restoredString.getStyle()));
            assertFalse("Base block comment must not retain imported strikethrough",
                TextStyle.isStrikeThrough(restoredBlockComment.getStyle()));
            assertFalse("Base number must not retain imported strikethrough",
                TextStyle.isStrikeThrough(restoredNumber.getStyle()));
            assertSame("Base restoration must preserve TextMateColorScheme identity",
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

    private static void assertStrikethrough(
        TextMateLanguage language,
        TextMateColorScheme colorScheme,
        String sourceLine,
        String tokenDescription
    ) {
        Span span = firstSpan(language, sourceLine, tokenDescription);
        assertTrue(tokenDescription + " must receive strikethrough",
            TextStyle.isStrikeThrough(span.getStyle()));
        assertEquals(tokenDescription + " foreground must remain independently theme-controlled",
            tokenForeground(tokenDescription),
            colorScheme.getColor(span.getForegroundColorId()));
    }

    private static int tokenForeground(String tokenDescription) {
        if ("canonical strikethrough".equals(tokenDescription)) return 0xFFFF3366;
        if ("strike alias".equals(tokenDescription)) return 0xFF33AA66;
        if ("line-through alias".equals(tokenDescription)) return 0xFF6699FF;
        throw new AssertionError("Unknown token description: " + tokenDescription);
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
