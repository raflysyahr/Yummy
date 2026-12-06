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

/** Verifies multi-scope fontStyle rules inherit the global foreground when omitted. */
@RunWith(RobolectricTestRunner.class)
public class SoraTextMateFontStyleMultiScopeWithoutForegroundRuntimeTest {

    @Test
    public void multiScopeFontStyleOnlyRuleAppliesToEveryScopeWithoutLeaking()
        throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FileProviderRegistry.getInstance().addFileProvider(
            new AssetsFileResolver(activity.getAssets()));

        String baseThemeJson = new AssetThemeResourceReader(activity.getAssets())
            .readUtf8("textmate/yummy-dark.json");
        String baseRegistryName = "yummy-step62-base";
        IThemeSource baseSource = IThemeSource.fromInputStream(
            new ByteArrayInputStream(baseThemeJson.getBytes(StandardCharsets.UTF_8)),
            "yummy-step62-base.json", null);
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
        editor.setText("if\n\"yummy\"\n// comment\ninstanceof");
        editor.setEditorLanguage(language);

        try {
            JSONArray rules = new JSONArray()
                .put(tokenDefaultForeground("#E6EDF3"))
                .put(multiScopeFontStyleRule());
            ResolvedEditorTheme importedTheme = new ResolvedEditorTheme(
                "step62-font-style-multi-scope-without-foreground",
                "Step 62 Font Style Multi-Scope Without Foreground",
                ThemeAppearance.DARK,
                rules,
                null,
                null,
                null
            );
            new SoraEditorThemeApplier().apply(editor, importedTheme, null, baseThemeJson);

            assertDecoratedToken(language, colorScheme, "if", "keyword.control");
            assertDecoratedToken(language, colorScheme, "\"yummy\"", "double-quoted string");
            assertDecoratedToken(language, colorScheme, "// comment", "line comment");

            Span unmatched = firstSpan(language, "instanceof", "unmatched sibling keyword");
            assertFalse("Unmatched sibling must not receive bold", TextStyle.isBold(unmatched.getStyle()));
            assertFalse("Unmatched sibling must not receive italic", TextStyle.isItalics(unmatched.getStyle()));
            assertNull("Unmatched sibling must not receive underline", unmatched.getUnderlineColor());
            assertEquals("Unmatched sibling must inherit the global token foreground",
                Color.parseColor("#E6EDF3"),
                colorScheme.getColor(unmatched.getForegroundColorId()));
            assertSame("Multi-scope activation must preserve TextMateColorScheme identity",
                colorScheme, editor.getColorScheme());

            assertTrue("Returning to Yummy base theme must succeed",
                registry.setTheme(baseRegistryName));
            Span restoredKeyword = firstSpan(language, "if", "restored keyword");
            assertFalse("Base keyword must not retain imported bold",
                TextStyle.isBold(restoredKeyword.getStyle()));
            assertFalse("Base keyword must not retain imported italic",
                TextStyle.isItalics(restoredKeyword.getStyle()));
            assertNull("Base keyword must not retain imported underline",
                restoredKeyword.getUnderlineColor());
            assertEquals("Base keyword foreground must be restored", 0xFFC792EA,
                colorScheme.getColor(restoredKeyword.getForegroundColorId()));

            Span restoredComment = firstSpan(language, "// comment", "restored base comment");
            assertTrue("Yummy base comment italic must be restored",
                TextStyle.isItalics(restoredComment.getStyle()));
            assertFalse("Base comment must not retain imported bold",
                TextStyle.isBold(restoredComment.getStyle()));
            assertNull("Base comment must not retain imported underline",
                restoredComment.getUnderlineColor());
            assertEquals("Base comment foreground must be restored", 0xFF7D8590,
                colorScheme.getColor(restoredComment.getForegroundColorId()));
            assertSame("Base restoration must preserve TextMateColorScheme identity",
                colorScheme, editor.getColorScheme());
        } finally {
            registry.setTheme(baseRegistryName);
            activity.finish();
        }
    }

    private static JSONObject tokenDefaultForeground(String foreground) throws Exception {
        return new JSONObject()
            .put("settings", new JSONObject().put("foreground", foreground));
    }

    private static JSONObject multiScopeFontStyleRule() throws Exception {
        JSONArray scopes = new JSONArray()
            .put("keyword.control")
            .put("string.quoted.double")
            .put("comment.line");
        // Intentionally omit foreground: all three scopes must inherit the global value.
        JSONObject settings = new JSONObject()
            .put("fontStyle", "bold italic underline");
        return new JSONObject()
            .put("scope", scopes)
            .put("settings", settings);
    }

    private static void assertDecoratedToken(
        TextMateLanguage language,
        TextMateColorScheme colorScheme,
        String sourceLine,
        String tokenDescription
    ) {
        Span span = firstSpan(language, sourceLine, tokenDescription);
        assertTrue(tokenDescription + " must receive bold", TextStyle.isBold(span.getStyle()));
        assertTrue(tokenDescription + " must receive italic", TextStyle.isItalics(span.getStyle()));
        assertNotNull(tokenDescription + " must receive underline", span.getUnderlineColor());
        assertEquals(tokenDescription + " must inherit the global token foreground",
            Color.parseColor("#E6EDF3"),
            colorScheme.getColor(span.getForegroundColorId()));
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
