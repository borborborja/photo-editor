# Localization coverage and verification

The English `values/strings.xml` remains the source of truth. The audit completed
8,655 missing locale entries in `strings-audit.xml`, preserving the existing
translations in `strings.xml`. The locales are French, German, Indonesian,
Japanese, Korean, Brazilian Portuguese, Thai, Simplified Chinese, and the three
Traditional Chinese resource configurations (Hant, Taiwan, Hong Kong).

The additions were drafted offline with the corresponding
[Argos Translate packages](https://github.com/argosopentech/argospm-index), using
CTranslate2. Package versions: en-de 1.3; en-ja and en-ko 1.1; en-fr, en-id, en-pt,
en-th, en-zh and en-zt 1.9. Application source and UI strings were not submitted
to a remote translation service. A second local model was evaluated, but its
short-label output was not used.

The editor terminology, common actions, masks, blend modes, RAW controls,
destructive export choices, save/recovery errors and detected malformed labels
were manually corrected. Technical identifiers such as `DNG`, `LUT`, `RAWmax`,
`4:4:4`, API names and format arguments retain their meaning.

This is complete **resource coverage**, not a certification of native-language
copy quality. The camera's long technical descriptions still include
machine-assisted translations and should receive native-speaker review before
a polished localized release. Automated tests cannot establish semantic quality.

## Regression gate

```sh
./gradlew :app:testDefaultPreviewUnitTest --tests '*TranslationResourcesTest'
./gradlew :app:lintDefaultPreview
uv run scripts/find_missing_strings.py
```

`TranslationResourcesTest` parses every shipped locale's XML, rejects duplicate
resource names, missing/empty strings, unresolved translation tokens, and
incompatible format arguments. Gradle declares the resources as test inputs so
resource-only edits rerun this check. Android resource compilation and lint
also validate XML escaping and Android formatting rules.
The existing translation inventory script now resolves paths relative to the
repository and merges all XML files, rather than reading obsolete Windows paths.

When adding a string, translate it in every shipped locale and preserve its
argument indices and types. Do not copy English prose into another locale just
to satisfy the gate, mark user-facing messages non-translatable, or add a lint
baseline to conceal missing translations. Locale-independent brand names and
technical identifiers may legitimately have identical text.
