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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** Verifies fontStyle-only token rules work without an explicit foreground color. */
@RunWith(RobolectricTestRunner.class)
public class SoraTextMateFontStyleWithoutForegroundRuntimeTest {

    @Test
    public void fontStyleOnlyRuleInheritsGlobalForegroundAndKeepsStylesScoped()
        throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FileProviderRegistry.getInstance().addFileProvider(
            new AssetsFileResolver(activity.getAssets()));

        String baseThemeJson = new AssetThemeResourceReader(activity.getAssets())
            .readUtf8("textmate/yummy-dark.json");
        String baseRegistryName = "yummy-step61-base";
        IThemeSource baseSource = IThemeSource.fromInputStream(
            new ByteArrayInputStream(baseThemeJson.getBytes(StandardCharsets.UTF_8)),
            "yummy-step61-base.json", null);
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
        editor.setText("if\n\"yummy\"\n// comment");
        editor.setEditorLanguage(language);

        try {
            // This rule intentionally contains fontStyle but no foreground. TextMate
            // must inherit the global token foreground while still applying decorations.
            JSONArray rules = new JSONArray()
                .put(tokenDefaultForeground("#E6EDF3"))
                .put(tokenRuleWithoutForeground("keyword.control", "bold italic"))
                .put(tokenRule("string.quoted.double", "#33AA66", "normal"));
            ResolvedEditorTheme importedTheme = new ResolvedEditorTheme(
                "step61-font-style-without-foreground",
                "Step 61 Font Style Without Foreground",
                ThemeAppearance.DARK,
                rules,
                null,
                null,
                null
            );
            new SoraEditorThemeApplier().apply(editor, importedTheme, null, baseThemeJson);

            Span keyword = firstSpan(language, "if", "fontStyle-only keyword");
            assertTrue("Keyword must receive bold without an explicit foreground",
                TextStyle.isBold(keyword.getStyle()));
            assertTrue("Keyword must receive italic without an explicit foreground",
                TextStyle.isItalics(keyword.getStyle()));
            assertNull("Bold/italic-only rule must not introduce underline",
                keyword.getUnderlineColor());
            assertEquals("Keyword must inherit the global token foreground",
                Color.parseColor("#E6EDF3"),
                colorScheme.getColor(keyword.getForegroundColorId()));

            Span string = firstSpan(language, "\"yummy\"", "explicit-foreground string");
            assertFalse("String must not inherit keyword bold", TextStyle.isBold(string.getStyle()));
            assertFalse("String normal must not retain italic decoration",
                TextStyle.isItalics(string.getStyle()));
            assertNull("String normal must not introduce underline", string.getUnderlineColor());
            assertEquals("Explicit string foreground must remain unchanged",
                Color.parseColor("#33AA66"),
                colorScheme.getColor(string.getForegroundColorId()));

            Span comment = firstSpan(language, "// comment", "unmatched comment scope");
            assertFalse("Unmatched comment must not inherit keyword bold",
                TextStyle.isBold(comment.getStyle()));
            assertFalse("Unmatched comment must not inherit keyword italic",
                TextStyle.isItalics(comment.getStyle()));
            assertNull("Unmatched comment must not inherit underline", comment.getUnderlineColor());
            assertEquals("Unmatched comment must use the global token foreground",
                Color.parseColor("#E6EDF3"),
                colorScheme.getColor(comment.getForegroundColorId()));
            assertSame("Applying fontStyle-only rules must preserve TextMateColorScheme identity",
                colorScheme, editor.getColorScheme());

            assertTrue("Returning to Yummy base theme must succeed",
                registry.setTheme(baseRegistryName));
            Span restoredKeyword = firstSpan(language, "if", "restored base keyword");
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

    private static JSONObject tokenRuleWithoutForeground(String scope, String fontStyle)
        throws Exception {
        return new JSONObject()
            .put("scope", scope)
            .put("settings", new JSONObject().put("fontStyle", fontStyle));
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
