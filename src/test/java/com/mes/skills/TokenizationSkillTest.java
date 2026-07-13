package com.mes.skills;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link TokenizationSkill} — verifies format-preserving masking
 * per data format and that non-sensitive fields pass through untouched.
 */
class TokenizationSkillTest {

    private final TokenizationSkill skill = new TokenizationSkill();

    @Test
    void masksCreditCardKeepingLastFourDigits() {
        assertThat(skill.tokenize("4111-1111-1111-1234", "string"))
                .isEqualTo("****-****-****-1234");
    }

    @Test
    void masksUnseparatedCreditCard() {
        assertThat(skill.tokenize("4111111111111234", "string"))
                .isEqualTo("************1234");
    }

    @Test
    void masksSsnKeepingLastFourDigits() {
        assertThat(skill.tokenize("123-45-6789", "string"))
                .isEqualTo("***-**-6789");
    }

    @Test
    void masksEmailKeepingFirstCharAndTld() {
        assertThat(skill.tokenize("jane@example.com", "string"))
                .isEqualTo("j***@*****.com");
    }

    @Test
    void masksNameKeepingFirstLetterOfEachWord() {
        assertThat(skill.tokenize("Jane Doe", "string"))
                .isEqualTo("J*** D**");
    }

    @Test
    void masksAlphanumericIdKeepingLeadingPrefix() {
        assertThat(skill.tokenize("ACC-00124", "string"))
                .isEqualTo("ACC-*****");
    }

    @Test
    void tokenizeSamplesMasksEveryValueForSensitiveField() {
        List<String> masked = skill.tokenizeSamples(
                List.of("4111-1111-1111-1234", "5500-0000-0000-0004"), "string", true);
        assertThat(masked).containsExactly("****-****-****-1234", "****-****-****-0004");
    }

    @Test
    void nonSensitiveFieldPassesThroughUnmasked() {
        List<String> samples = List.of("Widget", "Gadget", "Sprocket");
        List<String> result = skill.tokenizeSamples(samples, "string", false);

        // No masking applied — values returned verbatim.
        assertThat(result).containsExactlyElementsOf(samples);
    }

    @Test
    void nullAndBlankValuesAreLeftUnchanged() {
        assertThat(skill.tokenize(null, "string")).isNull();
        assertThat(skill.tokenize("", "string")).isEmpty();
        assertThat(skill.tokenize("   ", "string")).isEqualTo("   ");
    }

    @Test
    void sensitiveMaskNeverEqualsOriginalMultiCharValue() {
        String card = "4111-1111-1111-1234";
        assertThat(skill.tokenize(card, "string")).isNotEqualTo(card);
    }
}
