package io.github.rosemoe.sora.langs.textmate;

import android.annotation.SuppressLint;
import android.graphics.Color;

import org.eclipse.tm4e.core.grammar.IGrammar;
import org.eclipse.tm4e.core.internal.grammar.tokenattrs.EncodedTokenAttributes;
import org.eclipse.tm4e.core.internal.grammar.tokenattrs.StandardTokenType;
import org.eclipse.tm4e.core.internal.oniguruma.OnigRegExp;
import org.eclipse.tm4e.core.internal.oniguruma.OnigString;
import org.eclipse.tm4e.core.internal.theme.FontStyle;
import org.eclipse.tm4e.core.internal.theme.Theme;
import org.eclipse.tm4e.languageconfiguration.internal.model.LanguageConfiguration;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import io.github.rosemoe.sora.lang.styling.Span;
import io.github.rosemoe.sora.lang.styling.SpanFactory;
import io.github.rosemoe.sora.lang.styling.TextStyle;
import io.github.rosemoe.sora.langs.textmate.folding.IndentRange;
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry;
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel;
import io.github.rosemoe.sora.langs.textmate.utils.StringUtils;
import io.github.rosemoe.sora.text.ContentLine;
import io.github.rosemoe.sora.util.MyCharacter;
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme;

/** Compatibility bridge for the missing TextMate strikethrough flag in Sora 0.24.5. */
public final class YummyTextMateAnalyzerSupport {

    private YummyTextMateAnalyzerSupport() {
    }

    /** Must be called after TextMateLanguage.create() and before setEditorLanguage(). */
    public static void install(TextMateLanguage language) {
        if (language == null) {
            throw new IllegalArgumentException("TextMateLanguage is required");
        }

        TextMateAnalyzer current = language.textMateAnalyzer;
        if (current == null || current instanceof StrikethroughTextMateAnalyzer) {
            return;
        }

        try {
            IGrammar grammar = (IGrammar) readField(current, "grammar");
            LanguageConfiguration configuration =
                (LanguageConfiguration) readField(current, "configuration");
            ThemeRegistry registry = (ThemeRegistry) readField(current, "themeRegistry");

            StrikethroughTextMateAnalyzer replacement =
                new StrikethroughTextMateAnalyzer(language, grammar, configuration, registry);

            current.setReceiver(null);
            current.destroy();
            language.textMateAnalyzer = replacement;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(
                "Could not install Yummy's Sora TextMate strikethrough compatibility analyzer",
                error
            );
        }
    }

    private static Object readField(Object target, String name)
        throws ReflectiveOperationException {
        Field field = TextMateAnalyzer.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static final class StrikethroughTextMateAnalyzer extends TextMateAnalyzer {

        private final TextMateLanguage language;
        private final IGrammar grammar;

        StrikethroughTextMateAnalyzer(
            TextMateLanguage language,
            IGrammar grammar,
            LanguageConfiguration configuration,
            ThemeRegistry registry
        ) {
            super(language, grammar, configuration, registry);
            this.language = language;
            this.grammar = grammar;
        }

        @Override
        @SuppressLint("NewApi")
        public synchronized LineTokenizeResult<MyState, Span> tokenizeLine(
            CharSequence lineC,
            MyState state,
            int lineIndex
        ) {
            String line = lineC instanceof ContentLine
                ? ((ContentLine) lineC).toStringWithNewline()
                : lineC.toString();

            ArrayList<Span> spans = new ArrayList<>();
            var surrogate = StringUtils.checkSurrogate(line);
            var lineTokens = grammar.tokenizeLine2(
                line,
                state == null ? null : state.tokenizeState,
                Duration.ofSeconds(2)
            );

            int tokenCount = lineTokens.getTokens().length / 2;
            List<String> identifiers =
                language.createIdentifiers ? new ArrayList<>() : null;
            OnigRegExp foldingExpression = (OnigRegExp) readRuntimeField("cachedRegExp");
            Theme currentTheme = (Theme) readRuntimeField("theme");

            for (int i = 0; i < tokenCount; i++) {
                int start = StringUtils.convertUnicodeOffsetToUtf16(
                    line, lineTokens.getTokens()[2 * i], surrogate
                );
                if (i == 0 && start != 0) {
                    spans.add(SpanFactory.obtainNoExt(0, EditorColorScheme.TEXT_NORMAL));
                }

                int metadata = lineTokens.getTokens()[2 * i + 1];
                int foreground = EncodedTokenAttributes.getForeground(metadata);
                int fontStyle = EncodedTokenAttributes.getFontStyle(metadata);
                var tokenType = EncodedTokenAttributes.getTokenType(metadata);

                if (language.createIdentifiers && tokenType == StandardTokenType.Other) {
                    int end = i + 1 == tokenCount
                        ? lineC.length()
                        : StringUtils.convertUnicodeOffsetToUtf16(
                            line, lineTokens.getTokens()[2 * (i + 1)], surrogate
                        );

                    if (end > start && MyCharacter.isJavaIdentifierStart(line.charAt(start))) {
                        boolean identifier = true;
                        for (int j = start + 1; j < end; j++) {
                            if (!MyCharacter.isJavaIdentifierPart(line.charAt(j))) {
                                identifier = false;
                                break;
                            }
                        }
                        if (identifier) {
                            identifiers.add(line.substring(start, end));
                        }
                    }
                }

                boolean underline = (fontStyle & FontStyle.Underline) != 0;
                boolean strikeThrough = (fontStyle & FontStyle.Strikethrough) != 0;
                long style = TextStyle.makeStyle(
                    foreground + 255,
                    0,
                    (fontStyle & FontStyle.Bold) != 0,
                    (fontStyle & FontStyle.Italic) != 0,
                    strikeThrough
                );

                Span span = underline
                    ? SpanFactory.obtain(start, style)
                    : SpanFactory.obtainNoExt(start, style);
                span.setExtra(tokenType);

                if (underline) {
                    String color = currentTheme.getColor(foreground);
                    if (color != null && !"@default".equals(color)) {
                        span.setUnderlineColor(Color.parseColor(color));
                    }
                }
                spans.add(span);
            }

            return new LineTokenizeResult<>(
                new MyState(
                    lineTokens.getRuleStack(),
                    foldingExpression == null
                        ? null
                        : foldingExpression.search(OnigString.of(line), 0),
                    IndentRange.computeIndentLevel(
                        lineC, line.length() - 1, language.getTabSize()
                    ),
                    identifiers
                ),
                null,
                spans
            );
        }

        private Object readRuntimeField(String name) {
            try {
                return readField(this, name);
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException(
                    "Could not read Sora TextMate analyzer field: " + name,
                    error
                );
            }
        }

        @Override
        public void onChangeTheme(ThemeModel newTheme) {
            super.onChangeTheme(newTheme);
        }
    }
}
