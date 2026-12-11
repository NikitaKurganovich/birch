# Pinned CLDR plural snapshot

These files are the **only** input for the generated CLDR tables in
`:birch-resources-core`. They are vendored so table generation and verification
are fully reproducible and offline: no build step downloads CLDR data.

| File | Source path | SHA-256 |
|---|---|---|
| `plurals.json` | [`cldr-core/supplemental/plurals.json`](https://github.com/unicode-org/cldr-json/blob/49.0.0/cldr-json/cldr-core/supplemental/plurals.json) | `166cc4c4d7f45a3888c781e4e48974aab40f50bd42e592eacdcc79419f280353` |
| `ordinals.json` | [`cldr-core/supplemental/ordinals.json`](https://github.com/unicode-org/cldr-json/blob/49.0.0/cldr-json/cldr-core/supplemental/ordinals.json) | `3d2b2e70009e0d655f459683d1a32a124b13e75438c7ddc084e6597d3b460e6a` |
| `pluralRanges.json` | [`cldr-core/supplemental/pluralRanges.json`](https://github.com/unicode-org/cldr-json/blob/49.0.0/cldr-json/cldr-core/supplemental/pluralRanges.json) | `abe011d90159ccb3da91f21f879afbe7e32d7e057a8df098b15c14c90dbb5fbc` |

- Repository tag: [`unicode-org/cldr-json@49.0.0`](https://github.com/unicode-org/cldr-json/tree/49.0.0)
- CLDR version: **49**
- Unicode version: **16.0.0**
- License: [Unicode License V3](../../../THIRD_PARTY_LICENSES) (see the
  "Unicode CLDR data" entry; the license text ships with the repository).

## Generated outputs

`./gradlew :birch-resources-core:cldrGenerate` regenerates, from this snapshot:

- `src/commonMain/kotlin/dev/babananick/birch/resources/GeneratedCldrCardinalPlurals.kt`
- `src/commonMain/kotlin/dev/babananick/birch/resources/GeneratedCldrOrdinalPlurals.kt`
- `src/commonMain/kotlin/dev/babananick/birch/resources/GeneratedCldrPluralRanges.kt`

`./gradlew :birch-resources-core:jvmTest` verifies the snapshot checksums,
asserts the embedded CLDR/Unicode versions, and fails when the checked-in
tables drift from this snapshot. The test intentionally never skips: if the
snapshot is missing, the build fails rather than silently accepting stale rules.

## Updating CLDR

1. Download the three files from the new `unicode-org/cldr-json` release tag.
2. Replace the files here and update the tag, versions, and SHA-256 values in
   this README and in `CldrTableGenerator.PinnedCldr`.
3. Run `:birch-resources-core:cldrGenerate`, then `:birch-resources-core:jvmTest`.
4. Review the generated diff for newly added locales or categories.
