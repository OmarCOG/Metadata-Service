# TokenizationSkill

## Purpose

Protects sensitive sample values by replacing them with **format-preserving
tokens** before they leave the backend. Any field the Metadata Extraction Engine
flags as `pci_data` or `npi_data` has its sample values masked so the real
values never reach the UI or any download (JSON / CSV / PDF). Part of the
`com.mes.skills` package.

## Input / Output

- **Input:** a raw value string + the field's inferred type
  (`tokenize(String value, String fieldType)`), or a whole sample list plus the
  field's sensitivity decision (`tokenizeSamples(List<String> values,
  String fieldType, boolean sensitive)`).
- **Output:** the tokenized string / a new list of tokenized strings.
- `fieldType` is an **advisory** hint — the masking rule is chosen from the
  value's own detected format.

## Rule

- Tokenization is applied **only** to fields where `pci_data` **or** `npi_data`
  is `true`. Non-sensitive fields pass through unchanged (no masking) — this is
  enforced by `tokenizeSamples(..., sensitive=false)`, which returns the values
  verbatim.
- For a sensitive multi-character value the token is **never equal** to the
  original.

## Masking rules (by detected format)

| Format            | Example in → out                                  | Rule |
|-------------------|---------------------------------------------------|------|
| Credit card       | `4111-1111-1111-1234` → `****-****-****-1234`      | Mask all digits except the last 4; keep separators. |
| SSN               | `123-45-6789` → `***-**-6789`                      | Same last-4 rule. |
| Email             | `jane@example.com` → `j***@*****.com`              | Keep first char of local part; mask domain label; keep TLD. |
| Name              | `Jane Doe` → `J*** D**`                            | Keep the first letter of each word. |
| Alphanumeric ID / other | `ACC-00124` → `ACC-*****`                    | Keep the leading letter prefix; mask every other letter/digit; keep separators. This is the safe catch-all — no trailing hint revealed. |

Null / blank values are returned unchanged.

## Where it runs

- Applied in **`MetadataEnhancementSkill.enhance()` (Phase 4)**, after the
  `pci_data` / `npi_data` flags are known, before the `EnhancedMetadataResponse`
  is returned by `POST /api/upload/enhance`.
- Because downloads (JSON / CSV / PDF) are generated client-side from that
  response, tokenized values flow through to every export automatically — no raw
  sensitive value is ever sent to the frontend.

## Conventions

- Spring `@Component`; injected into `MetadataEnhancementSkill` via the
  constructor. Does not modify any parser agent.
