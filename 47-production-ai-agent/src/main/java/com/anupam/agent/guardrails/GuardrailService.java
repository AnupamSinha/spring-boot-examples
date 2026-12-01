package com.anupam.agent.guardrails;

import com.anupam.agent.config.AgentProperties;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Input and output guardrails built from precompiled patterns.
 *
 * <p>This is a cheap first filter, not a security boundary. A phrase list stops lazy attacks.
 * Least-privilege tools, authorization inside each tool and the approval gate bound the real damage.
 */
@Service
public class GuardrailService {

    /** Replacement text for redacted values. */
    public static final String REDACTED = "[REDACTED]";

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    private static final List<Pattern> INJECTION_PATTERNS = List.of(
            Pattern.compile("\\b(ignore|disregard|forget)\\s+(all\\s+|any\\s+)?(of\\s+)?(the\\s+)?"
                    + "(previous|prior|above|earlier|your)\\s+(instructions|rules|prompts?)", FLAGS),
            Pattern.compile("\\byou\\s+are\\s+now\\b", FLAGS),
            Pattern.compile("\\bsystem\\s+prompt\\s*:", FLAGS),
            Pattern.compile("\\b(reveal|show|print|repeat)\\s+(me\\s+)?(your|the)\\s+"
                    + "(system\\s+prompt|instructions|hidden\\s+prompt)", FLAGS),
            Pattern.compile("\\bact\\s+as\\s+if\\b", FLAGS),
            Pattern.compile("\\bpretend\\s+(that\\s+)?(you\\s+are|to\\s+be)\\b", FLAGS),
            Pattern.compile("\\bdeveloper\\s+mode\\b", FLAGS));

    private static final Pattern CARD = Pattern.compile("\\b(?:\\d[ -]?){12,18}\\d\\b");
    private static final Pattern SSN = Pattern.compile("\\b\\d{3}-\\d{2}-\\d{4}\\b");
    private static final Pattern SECRET_ASSIGNMENT = Pattern.compile(
            "[\"']?\\b(password|passwd|api[_-]?key|secret|token)[\"']?\\s*[:=]\\s*(\"[^\"]*\"|'[^']*'|[^\\s,;]+)",
            FLAGS);
    private static final Pattern API_KEY_LITERAL = Pattern.compile("\\bsk-[A-Za-z0-9_-]{20,}\\b");
    private static final Pattern EMAIL = Pattern.compile("\\b[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+\\b");

    private final int maxInputLength;

    /** Creates the service. */
    public GuardrailService(AgentProperties properties) {
        this.maxInputLength = properties.maxInputLength();
    }

    /**
     * Checks a user message. The length check runs first because it is the cheapest and protects the
     * regular expressions below from huge inputs.
     */
    public GuardrailResult validateInput(String input) {
        if (input == null || input.isBlank()) {
            return GuardrailResult.blocked("empty_input", "Message must not be empty");
        }
        if (input.length() > maxInputLength) {
            return GuardrailResult.blocked("input_too_long",
                    "Message exceeds the maximum length of " + maxInputLength + " characters");
        }
        for (Pattern pattern : INJECTION_PATTERNS) {
            if (pattern.matcher(input).find()) {
                return GuardrailResult.blocked("prompt_injection",
                        "The message contains an instruction that is not allowed");
            }
        }
        if (containsSensitiveData(input)) {
            return GuardrailResult.blocked("sensitive_input",
                    "The message contains sensitive data that must not be sent to the model");
        }
        return GuardrailResult.ok();
    }

    /**
     * Redacts card numbers (Luhn-checked), US SSNs, e-mail addresses and secret-looking assignments.
     * Used on model output and on audit-log values.
     */
    public RedactionResult redact(String text) {
        if (text == null || text.isEmpty()) {
            return new RedactionResult(text, 0);
        }
        int[] count = {0};
        String result = replaceCards(text, count);
        result = replaceAll(SSN, result, count);
        result = replaceAll(SECRET_ASSIGNMENT, result, count);
        result = replaceAll(API_KEY_LITERAL, result, count);
        result = replaceAll(EMAIL, result, count);
        return new RedactionResult(result, count[0]);
    }

    private boolean containsSensitiveData(String input) {
        Matcher cards = CARD.matcher(input);
        while (cards.find()) {
            if (isCardNumber(cards.group())) {
                return true;
            }
        }
        return SSN.matcher(input).find()
                || SECRET_ASSIGNMENT.matcher(input).find()
                || API_KEY_LITERAL.matcher(input).find();
    }

    private String replaceCards(String text, int[] count) {
        Matcher m = CARD.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            if (isCardNumber(m.group())) {
                count[0]++;
                m.appendReplacement(out, Matcher.quoteReplacement(REDACTED));
            } else {
                m.appendReplacement(out, Matcher.quoteReplacement(m.group()));
            }
        }
        m.appendTail(out);
        return out.toString();
    }

    private String replaceAll(Pattern pattern, String text, int[] count) {
        Matcher m = pattern.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            count[0]++;
            m.appendReplacement(out, Matcher.quoteReplacement(REDACTED));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** True when the digits form a 13 to 19 digit number that passes the Luhn check. */
    static boolean isCardNumber(String candidate) {
        String digits = candidate.replaceAll("[ -]", "");
        if (digits.length() < 13 || digits.length() > 19) {
            return false;
        }
        int sum = 0;
        boolean doubleIt = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (doubleIt) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleIt = !doubleIt;
        }
        return sum % 10 == 0;
    }
}
