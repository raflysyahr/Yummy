package com.termux.app.theme.sora;

import android.app.Activity;

import com.termux.app.theme.io.AssetThemeResourceReader;
import com.termux.app.theme.io.ThemeResourceReader;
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
import java.util.concurrent.atomic.AtomicInteger;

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
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** Verifies external TextMate resources are reloaded instead of reusing stale registry entries. */
@RunWith(RobolectricTestRunner.class)
public class SoraTextMateExternalThemeResourceReloadRuntimeTest {

    @Test
    public void changedExternalResourceWithSameThemeIdAndPathCreatesFreshRuntimeTheme()
        throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FileProviderRegistry.getInstance().addFileProvider(
            new AssetsFileResolver(activity.getAssets()));

        String baseThemeJson = new AssetThemeResourceReader(activity.getAssets())
            .readUtf8("textmate/yummy-dark.json");
        String baseRegistryName = "yummy-step65-base";
        IThemeSource baseSource = IThemeSource.fromInputStream(
            new ByteArrayInputStream(baseThemeJson.getBytes(StandardCharsets.UTF_8)),
            "yummy-step65-base.json", null);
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
        editor.setText("if");
        editor.setEditorLanguage(language);

        int baseEditorBackground = colorScheme.getColor(EditorColorScheme.WHOLE_BACKGROUND);
        int baseEditorForeground = colorScheme.getColor(EditorColorScheme.TEXT_NORMAL);
        String[] currentResource = {
            externalThemeJson(baseThemeJson, "#FF3366", "bold")
        };
        AtomicInteger reads = new AtomicInteger();
        ThemeResourceReader reader = relativePath -> {
            assertEquals("The package-relative external theme path must be preserved",
                "themes/runtime-theme.json", relativePath);
            reads.incrementAndGet();
            return currentResource[0];
        };
        ResolvedEditorTheme externalTheme = new ResolvedEditorTheme(
            "step65-external-theme",
            "Step 65 External Theme",
            ThemeAppearance.DARK,
            null,
            "themes/runtime-theme.json",
            null,
            null
        );
        SoraEditorThemeApplier applier = new SoraEditorThemeApplier();

        try {
            applier.apply(editor, externalTheme, reader, baseThemeJson);

            Span firstActivation = firstSpan(language, "first external activation");
            assertEquals("First external resource foreground must be active",
                0xFFFF3366, colorScheme.getColor(firstActivation.getForegroundColorId()));
            assertTrue("First external resource must apply bold",
                TextStyle.isBold(firstActivation.getStyle()));
            assertFalse("First external resource must not apply italic",
                TextStyle.isItalics(firstActivation.getStyle()));

            // Keep the exact theme ID and resource path; only the resource bytes change.
            currentResource[0] = externalThemeJson(baseThemeJson, "#33AA66", "italic");
            applier.apply(editor, externalTheme, reader, baseThemeJson);

            Span reloaded = firstSpan(language, "reloaded external resource");
            assertEquals("Changed resource must replace the cached foreground",
                0xFF33AA66, colorScheme.getColor(reloaded.getForegroundColorId()));
            assertFalse("Reloaded resource must remove the previous bold flag",
                TextStyle.isBold(reloaded.getStyle()));
            assertTrue("Reloaded resource must apply its new italic flag",
                TextStyle.isItalics(reloaded.getStyle()));
            assertSame("External theme reload must preserve TextMateColorScheme identity",
                colorScheme, editor.getColorScheme());
            assertEquals("External resource must be read once per activation", 2, reads.get());
            assertEquals("External syntax activation must preserve Editor UI background",
                baseEditorBackground, colorScheme.getColor(EditorColorScheme.WHOLE_BACKGROUND));
            assertEquals("External syntax activation must preserve Editor UI foreground",
                baseEditorForeground, colorScheme.getColor(EditorColorScheme.TEXT_NORMAL));
        } finally {
            registry.setTheme(baseRegistryName);
            activity.finish();
        }
    }

    private static String externalThemeJson(
        String baseThemeJson,
        String foreground,
        String fontStyle
    ) throws Exception {
        JSONObject document = new JSONObject(baseThemeJson);
        document.put("name", "Step 65 External Runtime Theme");
        document.put("type", "dark");
        JSONArray rules = new JSONArray().put(
            new JSONObject()
                .put("scope", "keyword.control")
                .put("settings", new JSONObject()
                    .put("foreground", foreground)
                    .put("fontStyle", fontStyle))
        );
        document.put("tokenColors", rules);
        return document.toString();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Span firstSpan(TextMateLanguage language, String description) {
        IncrementalAnalyzeManager analyzer =
            (IncrementalAnalyzeManager) language.getAnalyzeManager();
        IncrementalAnalyzeManager.LineTokenizeResult result = analyzer.tokenizeLine(
            new ContentLine("if"), analyzer.getInitialState(), 0);
        List<Span> spans = result.spans;
        if (spans == null || spans.isEmpty()) {
            throw new AssertionError("TextMate did not produce spans for " + description);
        }
        for (Span span : spans) {
            if (span.getColumn() == 0) return span;
            if (span.getColumn() > 0) break;
        }
        throw new AssertionError("TextMate did not produce a span at column 0 for " + description);
    }
}
