package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Every SQL the code sends takes its values as parameters (ADR 168): the text of a statement is made only of what the
 * code itself writes. The check reads every main source of the services and their modules and finds each place that
 * hands SQL text to the database: JdbcClient's {@code sql}, the JDBC templates' methods, JDBC's connections and
 * statements, and JPA's queries ({@code @Query} takes constants by the language's own rule). The text there may be
 * made of literals and text blocks; constants, fixed when their class loads; a choice between such pieces; a local
 * variable, or a private method's parameter, given only such pieces; a StringBuilder given only such pieces; and the
 * index of a loop, which numbers a parameter's name. Anything else is a value pasted into the text, and fails the check
 * with its file and line.
 */
@Tag("security")
class SqlTextTest {

    private static final Path SOURCES = Path.of(System.getProperty("ledger.tests.sources", "/workspace"));

    private static final Pattern SINK = Pattern.compile(
            "(\\w+)?\\s*\\.\\s*(sql|query|queryForObject|queryForList|queryForMap|queryForStream|queryForRowSet|update"
                    + "|batchUpdate|execute|executeQuery|executeUpdate|executeLargeUpdate|addBatch|prepareStatement"
                    + "|prepareCall|nativeSQL|createNativeQuery|createQuery)\\s*\\(");
    private static final Pattern SPRING_TEMPLATE = Pattern.compile(
            "\\b(JdbcTemplate|NamedParameterJdbcTemplate|JdbcOperations|NamedParameterJdbcOperations)\\s+(\\w+)\\s*[;=,)]");
    private static final Pattern JDBC_OBJECT =
            Pattern.compile("\\b(Connection|Statement|PreparedStatement|CallableStatement)\\s+(\\w+)\\s*[;=,)]");
    private static final Pattern JPA_OBJECT = Pattern.compile("\\bEntityManager\\s+(\\w+)\\s*[;=,)]");
    private static final Pattern CONSTANT =
            Pattern.compile("\\bstatic\\s+final\\s+[\\w<>\\[\\], .?]+?\\s+([A-Z][A-Z0-9_]*)\\s*[=;]");
    private static final Pattern QUALIFIED_CONSTANT = Pattern.compile("(?:[A-Za-z_]\\w*\\.)*([A-Z][A-Z0-9_]*)");
    /** What follows the parameters of a method's declaration, and never those of a call. */
    private static final Pattern DECLARED = Pattern.compile("\\s*(?:throws[^{;]*)?\\{");

    @Test
    void everySqlTextIsMadeOfTheCodesOwnPieces() throws IOException {
        List<Path> files = new ArrayList<>();
        for (String root : List.of("common", "domain", "services")) {
            try (Stream<Path> walk = Files.walk(SOURCES.resolve(root))) {
                walk.filter(path -> path.toString().endsWith(".java"))
                        .filter(path -> path.toString().contains("/src/main/java/"))
                        .forEach(files::add);
            }
        }
        Map<Path, String> masked = new java.util.HashMap<>();
        Set<String> constants = new HashSet<>();
        for (Path file : files) {
            String text = masked(Files.readString(file, StandardCharsets.UTF_8));
            masked.put(file, text);
            Matcher constant = CONSTANT.matcher(text);
            while (constant.find()) {
                constants.add(constant.group(1));
            }
        }
        List<String> pasted = new ArrayList<>();
        int sinks = 0;
        for (Path file : files) {
            Findings findings = check(masked.get(file), constants);
            sinks += findings.sinks();
            findings.pasted().forEach(line -> pasted.add(SOURCES.relativize(file) + ":" + line));
        }
        assertThat(sinks)
                .as("places that hand SQL text to the database, found by the check")
                .isGreaterThan(400);
        assertThat(pasted)
                .as("SQL text made with something other than the code's own pieces")
                .isEmpty();
    }

    /** The check itself tells a value pasted into SQL from SQL made of the code's own pieces. */
    @Test
    void theCheckTellsAPastedValueFromTheCodesOwnPieces() {
        Set<String> constants = Set.of("SELECT");
        String good = """
                class Good {
                    private static final String SELECT = "SELECT id FROM t ";
                    List<Row> find(String name, boolean locked, List<Integer> numbers) {
                        StringBuilder sql = new StringBuilder(SELECT).append("WHERE name = :name");
                        for (int i = 0; i < numbers.size(); i++) {
                            sql.append(i == 0 ? " AND n IN (" : ", ").append(":n").append(i);
                        }
                        String lock = locked ? " FOR UPDATE" : "";
                        jdbc.sql(SELECT + "WHERE id = :id" + lock);
                        jdbc.sql(SELECT + (name == null ? "" : "WHERE name = :name"));
                        return jdbc.sql(sql.toString()).param("name", name).query(MAPPER).list();
                    }
                }
                """;
        assertThat(check(masked(good), constants).pasted()).isEmpty();
        assertThat(check(masked(good), constants).sinks()).isEqualTo(3);
        Map<String, String> bad = Map.of(
                "a value concatenated",
                "class Bad { void f(String name) { jdbc.sql(\"SELECT id FROM t WHERE name = '\" + name + \"'\"); } }",
                "a value appended",
                "class Bad { void f(String name) { StringBuilder sql = new StringBuilder(\"SELECT id FROM t\");"
                        + " sql.append(\" WHERE name = '\").append(name).append(\"'\"); jdbc.sql(sql.toString()); } }",
                "a value formatted",
                "class Bad { void f(String name) { jdbc.sql(\"SELECT id FROM t WHERE name = '%s'\".formatted(name)); } }",
                "a public method's parameter",
                "class Bad { public void f(String where) { jdbc.sql(\"SELECT id FROM t WHERE \" + where); } }",
                "a template given a pasted value",
                "import org.springframework.jdbc.core.JdbcTemplate; class Bad { JdbcTemplate template;"
                        + " void f(long amount) { template.update(\"UPDATE t SET amount = \" + amount); } }",
                "a private method given a public one's parameter",
                """
                class Bad {
                    public List<Row> f(String clause) {
                        return find(clause);
                    }
                    private List<Row> find(String where) {
                        return jdbc.sql("SELECT id FROM t WHERE " + where).query(MAPPER).list();
                    }
                }
                """,
                "an overload's call that pastes a value",
                """
                class Bad {
                    List<Row> find(UUID id) {
                        return find(id, "");
                    }
                    public List<Row> lockAll(String extra) {
                        return find(null, extra);
                    }
                    private List<Row> find(UUID id, String lock) {
                        return jdbc.sql("SELECT id FROM t WHERE id = :id" + lock).query(MAPPER).list();
                    }
                }
                """);
        bad.forEach((shape, source) ->
                assertThat(check(masked(source), constants).pasted()).as(shape).hasSize(1));
    }

    /**
     * A value with SQL in it goes in as a parameter: it is kept and answered as it came, and a search for it finds what
     * holds that text and nothing else.
     */
    @Test
    void aValueWithSqlInItIsKeptAsItCame() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        organization.wallet("customer");
        organization.wallet("merchant");
        String name = "Synthetic O'Neil'); DROP TABLE accounts.accounts; --";
        String reference = "SYN-' OR '1'='1-" + UUID.randomUUID();
        Api.Reply created = api.post(
                        "/api/v1/wallets",
                        Map.of(
                                "holder",
                                Map.of("kind", "customer", "externalReference", reference, "name", name),
                                "currency",
                                "COP"))
                .expect(201);
        assertThat(created.string("/holder/name")).isEqualTo(name);
        assertThat(created.string("/holder/externalReference")).isEqualTo(reference);
        JsonNode found = api.get("/api/v1/wallets?q=" + URLEncoder.encode("' OR '1'='1", StandardCharsets.UTF_8))
                .expect(200)
                .json();
        assertThat(found.at("/items").size())
                .as("only the wallet whose reference holds the text")
                .isEqualTo(1);
        assertThat(found.at("/items/0/id").asString()).isEqualTo(created.string("/id"));
        assertThat(api.get("/api/v1/wallets/" + created.string("/id"))
                        .expect(200)
                        .string("/holder/name"))
                .isEqualTo(name);
    }

    private record Findings(int sinks, List<String> pasted) {}

    /** Every place in this masked source that hands SQL text to the database, and those whose text has a value in it. */
    private static Findings check(String text, Set<String> constants) {
        Source source = new Source(text, constants);
        Set<String> templates = new HashSet<>();
        collect(SPRING_TEMPLATE, text, text.contains("org.springframework.jdbc"), templates);
        collect(JDBC_OBJECT, text, text.contains("java.sql."), templates);
        Matcher jpa = JPA_OBJECT.matcher(text);
        while (jpa.find() && text.contains("jakarta.persistence")) {
            templates.add(jpa.group(1));
        }
        int sinks = 0;
        List<String> pasted = new ArrayList<>();
        Matcher sink = SINK.matcher(text);
        while (sink.find()) {
            String receiver = sink.group(1);
            boolean sql = sink.group(2).equals("sql") || (receiver != null && templates.contains(receiver));
            if (!sql) {
                continue;
            }
            List<String> arguments = arguments(text, sink.end() - 1);
            if (arguments.isEmpty() || arguments.getFirst().isEmpty()) {
                continue;
            }
            sinks++;
            String first = arguments.getFirst();
            if (!source.safe(first, new HashSet<>())) {
                pasted.add(line(text, sink.start()) + ": " + first.replaceAll("\\s+", " "));
            }
        }
        return new Findings(sinks, pasted);
    }

    private static void collect(Pattern pattern, String text, boolean imported, Set<String> names) {
        if (!imported) {
            return;
        }
        Matcher found = pattern.matcher(text);
        while (found.find()) {
            names.add(found.group(2));
        }
    }

    /** What a masked source holds, and whether an expression in it is made only of the code's own pieces. */
    private static final class Source {

        private final String text;
        private final Set<String> constants;

        Source(String text, Set<String> constants) {
            this.text = text;
            this.constants = constants;
        }

        boolean safe(String expression, Set<String> seen) {
            String e = unwrap(expression.strip());
            if (e.isEmpty()) {
                return false;
            }
            int question = topLevel(e, '?');
            if (question >= 0) {
                int colon = colonOf(e, question);
                return colon > question
                        && safe(e.substring(question + 1, colon), seen)
                        && safe(e.substring(colon + 1), seen);
            }
            List<String> operands = split(e, '+');
            if (operands.size() > 1) {
                return operands.stream().allMatch(operand -> safe(operand, seen));
            }
            if (e.equals("\"S\"") || e.equals("'C'") || e.matches("\\d+")) {
                return true;
            }
            Matcher constant = QUALIFIED_CONSTANT.matcher(e);
            if (constant.matches()) {
                return constants.contains(constant.group(1));
            }
            Matcher built = Pattern.compile("([a-z]\\w*)\\.toString\\(\\)").matcher(e);
            if (built.matches()) {
                return builder(built.group(1), seen);
            }
            if (e.matches("[a-z]\\w*")) {
                return local(e, seen);
            }
            return false;
        }

        /** A loop's index, a StringBuilder, a local variable or a private method's parameter: given only safe pieces. */
        private boolean local(String name, Set<String> seen) {
            if (!seen.add(name)) {
                return true;
            }
            if (Pattern.compile("for\\s*\\(\\s*int\\s+" + name + "\\b")
                    .matcher(text)
                    .find()) {
                return true;
            }
            if (Pattern.compile("\\bStringBuilder\\s+" + name + "\\b")
                    .matcher(text)
                    .find()) {
                return builder(name, seen);
            }
            boolean known = false;
            Matcher assigned =
                    Pattern.compile("(?<![\\w.])" + name + "\\s*(\\+?=)(?!=)").matcher(text);
            while (assigned.find()) {
                known = true;
                if (!safe(statementFrom(assigned.end()), seen)) {
                    return false;
                }
            }
            Matcher parameter = Pattern.compile("(?m)^[ \\t]*((?:(?:public|protected|private|static|final|synchronized)"
                            + "\\s+)*)[\\w<>\\[\\], .?]+?\\s+(\\w+)\\s*\\(([^()]*\\bString\\s+" + name
                            + "\\b[^()]*)\\)\\s*(?:throws[^{]*)?\\{")
                    .matcher(text);
            while (parameter.find()) {
                known = true;
                if (!parameter.group(1).contains("private")) {
                    return false;
                }
                String method = parameter.group(2);
                List<String> declared = split(parameter.group(3), ',');
                int index = -1;
                for (int position = 0; position < declared.size(); position++) {
                    if (declared.get(position).strip().endsWith(" " + name)) {
                        index = position;
                    }
                }
                Matcher call =
                        Pattern.compile("(?<![\\w.])" + method + "\\s*\\(").matcher(text);
                while (call.find()) {
                    int close = closing(text, call.end() - 1);
                    if (close < 0
                            || DECLARED.matcher(text)
                                    .region(close + 1, text.length())
                                    .lookingAt()) {
                        continue; // the method's declaration, or an overload's
                    }
                    List<String> given = arguments(text, call.end() - 1);
                    if (given.size() != declared.size()) {
                        continue; // an overload with other parameters: another method, checked as its own
                    }
                    if (index < 0 || !safe(given.get(index), seen)) {
                        return false;
                    }
                }
            }
            return known;
        }

        /** A StringBuilder made and appended to only with safe pieces, and handed only to methods that do the same. */
        private boolean builder(String name, Set<String> seen) {
            Matcher made = Pattern.compile("\\bStringBuilder\\s+" + name + "\\s*=\\s*new\\s+StringBuilder\\s*\\(")
                    .matcher(text);
            while (made.find()) {
                List<String> given = arguments(text, made.end() - 1);
                if (!given.isEmpty() && !given.getFirst().isEmpty() && !safe(given.getFirst(), seen)) {
                    return false;
                }
                if (!appendsSafe(statementFrom(made.end() - 1), seen)) {
                    return false;
                }
            }
            Matcher used = Pattern.compile("(?<![\\w.])" + name + "\\s*\\.\\s*(append|insert)\\s*\\(")
                    .matcher(text);
            while (used.find()) {
                if (!appendsSafe(statementFrom(used.start()), seen)) {
                    return false;
                }
            }
            Matcher handed = Pattern.compile("(?<![\\w.])(\\w+)\\s*\\(([^()]*(?<![\\w.])" + name + "\\b[^()]*)\\)")
                    .matcher(text);
            while (handed.find()) {
                String method = handed.group(1);
                if (method.equals("StringBuilder") || method.equals("toString")) {
                    continue;
                }
                Matcher declared = Pattern.compile(
                                "\\b" + method + "\\s*\\(([^()]*\\bStringBuilder\\s+(\\w+)[^()]*)\\)")
                        .matcher(text);
                while (declared.find()) {
                    if (!declared.group(2).equals(name) && !builder(declared.group(2), seen)) {
                        return false;
                    }
                }
            }
            return true;
        }

        private boolean appendsSafe(String statement, Set<String> seen) {
            Matcher append = Pattern.compile("\\.\\s*(append|insert)\\s*\\(").matcher(statement);
            while (append.find()) {
                List<String> given = arguments(statement, append.end() - 1);
                String piece = append.group(1).equals("insert") && given.size() > 1 ? given.get(1) : given.getFirst();
                if (!safe(piece, seen)) {
                    return false;
                }
            }
            return true;
        }

        /** The text from {@code start} to the end of its statement: the first semicolon outside parentheses. */
        private String statementFrom(int start) {
            int depth = 0;
            for (int index = start; index < text.length(); index++) {
                char c = text.charAt(index);
                if (c == '(' || c == '[' || c == '{') {
                    depth++;
                } else if (c == ')' || c == ']' || c == '}') {
                    depth--;
                    if (depth < 0) {
                        return text.substring(start, index);
                    }
                } else if (c == ';' && depth == 0) {
                    return text.substring(start, index);
                }
            }
            return text.substring(start);
        }
    }

    /** The source with its comments taken out, and every string, text block and character replaced by a mark. */
    static String masked(String source) {
        StringBuilder out = new StringBuilder(source.length());
        int index = 0;
        int length = source.length();
        while (index < length) {
            char c = source.charAt(index);
            if (source.startsWith("//", index)) {
                int end = source.indexOf('\n', index);
                index = end < 0 ? length : end;
            } else if (source.startsWith("/*", index)) {
                int end = source.indexOf("*/", index + 2);
                int stop = end < 0 ? length : end + 2;
                breaks(source, index, stop, out);
                index = stop;
            } else if (source.startsWith("\"\"\"", index)) {
                int at = index + 3;
                while (at < length && !source.startsWith("\"\"\"", at)) {
                    at += source.charAt(at) == '\\' ? 2 : 1;
                }
                int stop = Math.min(length, at + 3);
                out.append("\"S\"");
                breaks(source, index, stop, out);
                index = stop;
            } else if (c == '"' || c == '\'') {
                int at = index + 1;
                while (at < length && source.charAt(at) != c) {
                    at += source.charAt(at) == '\\' ? 2 : 1;
                }
                out.append(c == '"' ? "\"S\"" : "'C'");
                index = at + 1;
            } else {
                out.append(c);
                index++;
            }
        }
        return out.toString();
    }

    /** The line breaks between two places, so that the lines of the masked source are those of the source. */
    private static void breaks(String source, int from, int to, StringBuilder out) {
        for (int at = from; at < to; at++) {
            if (source.charAt(at) == '\n') {
                out.append('\n');
            }
        }
    }

    /** The arguments of the call whose opening parenthesis is at {@code open}, split where they are separated. */
    static List<String> arguments(String text, int open) {
        List<String> found = new ArrayList<>();
        int depth = 0;
        int start = open + 1;
        for (int index = open; index < text.length(); index++) {
            char c = text.charAt(index);
            if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
                if (depth == 0) {
                    String last = text.substring(start, index).strip();
                    if (!last.isEmpty() || !found.isEmpty()) {
                        found.add(last);
                    }
                    return found;
                }
            } else if (c == ',' && depth == 1) {
                found.add(text.substring(start, index).strip());
                start = index + 1;
            }
        }
        return found;
    }

    private static String unwrap(String expression) {
        String e = expression;
        while (e.startsWith("(") && e.endsWith(")") && closing(e, 0) == e.length() - 1) {
            e = e.substring(1, e.length() - 1).strip();
        }
        return e;
    }

    private static int closing(String e, int open) {
        int depth = 0;
        for (int index = open; index < e.length(); index++) {
            char c = e.charAt(index);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return index;
                }
            }
        }
        return -1;
    }

    private static int topLevel(String e, char wanted) {
        int depth = 0;
        for (int index = 0; index < e.length(); index++) {
            char c = e.charAt(index);
            if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
            } else if (c == wanted && depth == 0) {
                return index;
            }
        }
        return -1;
    }

    private static int colonOf(String e, int question) {
        int depth = 0;
        int nested = 0;
        for (int index = question + 1; index < e.length(); index++) {
            char c = e.charAt(index);
            if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
            } else if (depth == 0 && c == '?') {
                nested++;
            } else if (depth == 0 && c == ':') {
                if (nested == 0) {
                    return index;
                }
                nested--;
            }
        }
        return -1;
    }

    private static List<String> split(String e, char separator) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int index = 0; index < e.length(); index++) {
            char c = e.charAt(index);
            if (c == '(' || c == '[' || c == '{' || c == '<') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}' || c == '>') {
                depth--;
            } else if (c == separator && depth == 0) {
                parts.add(e.substring(start, index));
                start = index + 1;
            }
        }
        parts.add(e.substring(start));
        return parts;
    }

    private static int line(String text, int at) {
        int line = 1;
        for (int index = 0; index < at; index++) {
            if (text.charAt(index) == '\n') {
                line++;
            }
        }
        return line;
    }
}
