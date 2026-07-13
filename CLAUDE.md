# Metadata Extraction Service (MES)

Service that accepts an uploaded file of any supported type, extracts
field-level metadata, and returns a normalized result for a downstream
Metadata Extraction Engine.

## Stack

- **Backend:** Java + Spring Boot
- **Frontend:** React
- **Excel parsing:** Apache POI (`poi-ooxml`)
- **XML parsing:** Jackson Dataformat XML (`jackson-dataformat-xml`)

## Package structure (`com.mes`)

| Package        | Responsibility |
|----------------|----------------|
| `models`       | Data structures, notably the normalized `ParsedFile`. |
| `skills`       | Reusable units of logic (format detection, normalization). |
| `agents`       | Format-specific parsers (Excel, XML, ...). |
| `orchestrator` | Routing/coordination between detection and the parser agents. |
| `controllers`  | HTTP entry points. |

## Core conventions

- **Every parser returns a normalized `ParsedFile` object.** Downstream
  services must work regardless of the original file format.
- **Every parser agent applies `DataNormalizationSkill` before returning.**
  No agent returns a `ParsedFile` that has not been normalized.
- **Supported formats:** `json`, `csv`, `xml`, `xlsx`.
- **All code follows standard Spring Boot conventions** — constructor
  injection, `@Component` / `@Service` / `@RestController` stereotypes,
  package-by-layer layout, and no field injection.

## Main endpoint

```
POST /api/upload     (multipart/form-data, form field: file)
→ returns the normalized ParsedFile as JSON
```

The controller delegates to `FileParserOrchestrator`, which detects the format
and routes to the correct parser agent.

## Metadata fields (downstream engine — not produced by the parsers)

> **Ownership:** The field-level metadata schema below is produced by the
> downstream **Metadata Extraction Engine**, which consumes the parsers'
> `ParsedFile` output. The parser agents in this module do **not** infer or emit
> these fields — they emit the normalized `ParsedFile` (`fileFormat`,
> `fieldNames`, raw `records`) and nothing more. This section documents the
> engine's target schema so parser output stays compatible with it.

Each field the engine describes carries the following metadata:

| Field           | Meaning |
|-----------------|---------|
| `field_name`    | Name of the field/column. |
| `data_type`     | Inferred data type. |
| `nullable`      | Whether the field may contain nulls. |
| `sample_values` | Representative example values. |
| `unique_count`  | Count of distinct values. |
| `null_count`    | Count of null/empty values. |
| `description`   | Human-readable description. |
| `tags`          | Classification tags. |
| `pii_data`      | Boolean — Personally Identifiable Information (NIST SP 800-122). |
| `npi_data`      | Boolean — Nonpublic Personal Information, financial (GLBA). |
| `pci_data`      | Boolean — Payment card / cardholder data (PCI-DSS). |

- These three compliance flags are **multi-label** — a single field may be `true`
  for several at once (e.g. a card number is `pci_data` AND `pii_data` AND
  `npi_data`). Each is **boolean on every record** — never null/absent; default to
  `false` when not detected. The taxonomy (definitions, examples, name-pattern
  fallback, and the `/api/taxonomy` Help-Guide feed) lives in
  `skills/SensitiveDataTaxonomy.java`. (`phi_data` exists in the model but is
  dormant — not classified or surfaced.)

## Sensitive-data tokenization

- Any field flagged `pci_data` **or** `npi_data` has its `sample_values`
  replaced with **format-preserving tokens** before the response leaves the
  backend — raw sensitive values never reach the frontend or any download.
- Masking is applied in `MetadataEnhancementSkill.enhance()` (Phase 4, after the
  flags are known) via `TokenizationSkill`. Non-sensitive fields pass through
  unchanged.
- Examples: `4111-1111-1111-1234` → `****-****-****-1234`, `123-45-6789` →
  `***-**-6789`, `jane@example.com` → `j***@*****.com`, `Jane Doe` → `J*** D**`,
  `ACC-00124` → `ACC-*****`.
- The React preview marks tokenized rows with a lock icon and a red highlight,
  offers a **Show tokenized / Show masked** toggle (`[PROTECTED]`), and counts
  tokenized fields in the stats banner. Downloads (JSON/CSV/PDF) are generated
  client-side from the already-tokenized response, so they inherit the masking.
- Details: `.claude/skills/tokenization.md`.

## Component reference

Detailed per-component documentation lives alongside the code conventions:

- `.claude/skills/format-detection.md` — `FileFormatDetectionSkill`
- `.claude/skills/normalization.md` — `DataNormalizationSkill`
- `.claude/skills/tokenization.md` — `TokenizationSkill`
- `.claude/skills/excel-parser.md` — `ExcelParserAgent`
- `.claude/skills/xml-parser.md` — `XmlParserAgent`
- `.claude/agents/orchestrator.md` — `FileParserOrchestrator`
