// JR NetBeans AI Brain (JRNetbeansAIBrain)
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo - https://microrepair.net
// Project: https://github.com/jorodriguezpr/JRNetbeansAIBrain
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.
//
// SPDX-License-Identifier: Apache-2.0
package net.microrepair.jrnetbeansaibrain.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Runs the project's Pest or PHPUnit tests and reads the result from the JUnit report. */
public final class TestRunner {

    private TestRunner() {
    }

    /** One failed test. */
    public static final class Failure {
        public String test = "";
        public String file = "";
        public String text = "";
    }

    /** The result of one run. */
    public static final class Report {
        public int tests;
        public int skipped;
        public final List<Failure> failures = new ArrayList<>();
        /** The tests did not run or did not finish (PHP error, timeout...): what happened. */
        public String broken = "";
        public boolean stopped;
        public String output = "";
        public double seconds;

        public boolean passed() {
            return broken.isEmpty() && !stopped && failures.isEmpty();
        }

        public String summary() {
            if (stopped) {
                return "Stopped";
            }
            if (!broken.isEmpty()) {
                return "The tests could not finish";
            }
            return tests + " test" + (tests == 1 ? "" : "s") + ", " + failures.size() + " failed"
                    + (skipped > 0 ? ", " + skipped + " skipped" : "");
        }

        /** Equal to the one of an earlier run when the fix did not change anything. */
        public String signature() {
            StringBuilder b = new StringBuilder(broken.isEmpty() ? "" : "broken");
            for (Failure f : failures) {
                b.append('|').append(f.test).append('=').append(f.text);
            }
            return b.toString();
        }

        /** The failures for the AI, about {@code max} characters at most. */
        public String describe(int max) {
            if (!broken.isEmpty()) {
                return broken.length() > max ? broken.substring(0, max) + "\n..." : broken;
            }
            StringBuilder b = new StringBuilder();
            int n = 0;
            for (Failure f : failures) {
                String t = f.text.length() > 1800 ? f.text.substring(0, 1800) + "\n..." : f.text;
                String one = "- " + f.test + (f.file.isEmpty() ? "" : " (" + f.file + ")") + "\n" + t.indent(2);
                if (n > 0 && b.length() + one.length() > max) {
                    b.append("... and ").append(failures.size() - n).append(" more failed tests\n");
                    break;
                }
                b.append(one);
                n++;
            }
            return b.toString().stripTrailing();
        }
    }

    /** "php vendor/bin/pest" or "php vendor/bin/phpunit", or "" when the project has neither. */
    public static String command(Path root) {
        for (String t : new String[] {"pest", "phpunit"}) {
            if (Files.isRegularFile(root.resolve("vendor/bin/" + t))) {
                return "php vendor/bin/" + t;
            }
        }
        return "";
    }

    private static final Pattern TEST_COMMAND = Pattern.compile("\\bartisan\\s+test\\b|\\b(pest|phpunit)(\\.bat)?(\\s|$)"
            + "|\\bcomposer\\s+(run\\s+|run-script\\s+)?test\\b", Pattern.CASE_INSENSITIVE);

    public static boolean isTestCommand(String command) {
        return command != null && TEST_COMMAND.matcher(command).find();
    }

    /**
     * Why running the tests could erase the development database, or "" when it looks safe. Tests that use
     * RefreshDatabase empty the database they connect to; that is the one in .env unless phpunit.xml or .env.testing
     * name another, and always the cached one when the configuration is cached.
     */
    public static String databaseRisk(Path root) {
        if (!usesDatabaseReset(root)) {
            return "";
        }
        if (Files.isRegularFile(root.resolve("bootstrap/cache/config.php"))) {
            return "The configuration is cached (bootstrap/cache/config.php), so the test settings in phpunit.xml are "
                    + "ignored and the tests would erase your normal database. Run php artisan config:clear first.";
        }
        String own = envValue(read(root.resolve(".env")), "DB_DATABASE");
        String test = "";
        for (String n : new String[] {"phpunit.xml", "phpunit.dist.xml", "phpunit.xml.dist"}) {
            if (Files.isRegularFile(root.resolve(n))) {
                String x = read(root.resolve(n)).replaceAll("(?s)<!--.*?-->", "");
                Matcher m = Pattern.compile("<(?:env|server)\\b[^>]*\\bname=\"DB_DATABASE\"[^>]*>").matcher(x);
                if (m.find()) {
                    Matcher v = Pattern.compile("\\bvalue=\"([^\"]*)\"").matcher(m.group());
                    test = v.find() ? v.group(1) : "";
                }
                break;
            }
        }
        if (test.isEmpty()) {
            test = envValue(read(root.resolve(".env.testing")), "DB_DATABASE");
        }
        if (test.isEmpty()) {
            return "The tests reset the database (RefreshDatabase), and neither phpunit.xml nor .env.testing names a "
                    + "separate DB_DATABASE for them, so they would erase the database of your .env.";
        }
        if (test.equalsIgnoreCase(own)) {
            return "The tests reset the database (RefreshDatabase), and their DB_DATABASE is the same as in your .env, "
                    + "so they would erase it.";
        }
        return "";
    }

    private static boolean usesDatabaseReset(Path root) {
        Path dir = root.resolve("tests");
        if (!Files.isDirectory(dir)) {
            return false;
        }
        // an import alone ("use Illuminate\...\RefreshDatabase;") does nothing, a trait use or Pest uses() does
        Pattern reset = Pattern.compile("(?m)^(?!\\s*(?://|#|\\*|use\\s+Illuminate\\\\)).*\\b(?:RefreshDatabase|"
                + "LazilyRefreshDatabase|DatabaseMigrations|DatabaseTruncation|migrate:fresh|migrate:refresh)\\b");
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> p.toString().endsWith(".php") && Files.isRegularFile(p))
                    .anyMatch(p -> reset.matcher(read(p)).find());
        } catch (IOException | java.io.UncheckedIOException ex) {
            return true;
        }
    }

    private static String read(Path p) {
        try {
            return Files.isRegularFile(p) ? new String(Files.readAllBytes(p), StandardCharsets.UTF_8) : "";
        } catch (IOException ex) {
            return "";
        }
    }

    private static String envValue(String env, String name) {
        Matcher m = Pattern.compile("(?m)^\\s*" + name + "[ \\t]*=[ \\t]*([^\\r\\n#]*)").matcher(env);
        String v = "";
        while (m.find()) {
            v = m.group(1).trim().replaceAll("^[\"']|[\"']$", "");
        }
        return v;
    }

    /**
     * The test files that check the changed files (by the names they use: the model, controller, request, view
     * folder or route names), or null when a change can affect every test (routes, config, migrations, composer,
     * bootstrap, the base TestCase) and all of them should run.
     */
    public static List<String> affected(Path root, Collection<String> changed) {
        Set<String> names = new LinkedHashSet<>();
        Set<String> tests = new TreeSet<>();
        for (String c : changed) {
            String rel = c.replace('\\', '/');
            if (rel.startsWith("routes/") || rel.startsWith("config/") || rel.startsWith("database/migrations/")
                    || rel.startsWith("bootstrap/") || rel.equals("composer.json") || rel.equals("composer.lock")
                    || rel.equals("phpunit.xml") || rel.equals("tests/TestCase.php") || rel.equals("tests/Pest.php")
                    || rel.startsWith("app/Providers/") || rel.startsWith("app/Http/Middleware/")) {
                return null;
            }
            if (rel.startsWith("tests/") && rel.endsWith(".php")) {
                tests.add(rel);
                continue;
            }
            String file = rel.substring(rel.lastIndexOf('/') + 1);
            if (rel.startsWith("resources/views/")) {
                String folder = rel.substring("resources/views/".length());
                int slash = folder.indexOf('/');
                if (slash > 0) {
                    names.add(folder.substring(0, slash) + ".");
                }
                continue;
            }
            if (file.endsWith(".php")) {
                String cls = file.replaceFirst("\\.php$", "");
                names.add(cls);
                String base = cls.replaceFirst("^(Store|Update|Create|Delete|Destroy)", "")
                        .replaceFirst("(Controller|Request|Resource|Policy|Factory|Seeder|Observer|Service|Job|Mail|Notification)$", "");
                if (base.length() >= 3 && !base.equals(cls)) {
                    names.add(base);
                }
            }
        }
        Path dir = root.resolve("tests");
        if (Files.isDirectory(dir) && !names.isEmpty()) {
            try (Stream<Path> st = Files.walk(dir, 6)) {
                for (Path f : (Iterable<Path>) st.filter(x -> x.toString().endsWith(".php"))::iterator) {
                    String t = read(f);
                    String rel = root.relativize(f).toString().replace('\\', '/');
                    for (String n : names) {
                        boolean hit = n.endsWith(".") ? t.contains("'" + n) || t.contains("\"" + n)
                                : Pattern.compile("\\b" + Pattern.quote(n) + "\\b").matcher(t).find();
                        if (hit) {
                            tests.add(rel);
                            break;
                        }
                    }
                }
            } catch (IOException ex) {
                return null;
            }
        }
        return new ArrayList<>(tests);
    }

    /** Run all tests. {@code runner} can be stopped from another thread. */
    public static Report run(Path root, CommandRunner runner, int timeoutSeconds, Consumer<String> lines)
            throws IOException {
        return run(root, runner, timeoutSeconds, lines, null);
    }

    /**
     * Run the given test files only (null or empty = all tests). Pest gets the files; PHPUnit gets a --filter with
     * their class names (PHPUnit 9 takes one path only).
     */
    public static Report run(Path root, CommandRunner runner, int timeoutSeconds, Consumer<String> lines,
            List<String> only) throws IOException {
        String cmd = command(root);
        if (cmd.isEmpty()) {
            throw new IOException("This project has no Pest or PHPUnit in vendor/bin. Run composer install, or add it "
                    + "with composer require --dev phpunit/phpunit.");
        }
        if (only != null && !only.isEmpty()) {
            if (cmd.endsWith("pest")) {
                StringBuilder f = new StringBuilder();
                for (String o : only) {
                    f.append(" \"").append(o).append('"');
                }
                cmd += f;
            } else {
                List<String> classes = new ArrayList<>();
                for (String o : only) {
                    classes.add(o.substring(o.lastIndexOf('/') + 1).replaceFirst("\\.php$", ""));
                }
                cmd += " --filter \"(" + String.join("|", classes) + ")\"";
            }
        }
        Path xml = Files.createTempFile("jrbrain-tests", ".xml");
        try {
            CommandRunner.Result r = runner.run(cmd + " --log-junit \"" + xml + "\"", root, timeoutSeconds, lines);
            String report = read(xml);
            Report p = report.isBlank() ? new Report() : parse(report, root);
            String out;
            synchronized (r.output) {
                out = r.output.toString();
            }
            p.output = rel(out, root);
            p.seconds = r.millis / 1000.0;
            p.stopped = r.stopped;
            String tail = p.output.length() > 6000 ? p.output.substring(p.output.length() - 6000) : p.output;
            if (r.timedOut) {
                p.broken = "The tests did not finish in " + timeoutSeconds + " s and were stopped.\n" + tail;
            } else if (r.exit != 0 && p.failures.isEmpty()) {
                p.broken = cmd + " ended with exit code " + r.exit + " without a failed test:\n" + tail.strip();
            }
            return p;
        } finally {
            Files.deleteIfExists(xml);
        }
    }

    static Report parse(String xml, Path root) {
        Report p = new Report();
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            NodeList cases = f.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(
                    xml.getBytes(StandardCharsets.UTF_8))).getElementsByTagName("testcase");
            for (int k = 0; k < cases.getLength(); k++) {
                Element c = (Element) cases.item(k);
                p.tests++;
                for (Node n = c.getFirstChild(); n != null; n = n.getNextSibling()) {
                    if (n.getNodeName().equals("skipped")) {
                        p.skipped++;
                    } else if (n.getNodeName().equals("failure") || n.getNodeName().equals("error")) {
                        Failure x = new Failure();
                        x.test = (c.getAttribute("class").isEmpty() ? "" : c.getAttribute("class") + "::")
                                + c.getAttribute("name");
                        x.file = rel(c.getAttribute("file"), root).replace('\\', '/').replaceAll("::.*$", "")
                                + (c.getAttribute("line").isEmpty() ? "" : ":" + c.getAttribute("line"));
                        x.text = rel(n.getTextContent(), root).strip();
                        p.failures.add(x);
                        break;
                    }
                }
            }
        } catch (IOException | javax.xml.parsers.ParserConfigurationException | org.xml.sax.SAXException ex) {
            p.broken = "The test report could not be read (" + ex.getMessage() + ").";
        }
        return p;
    }

    private static String rel(String s, Path root) {
        String a = root.toAbsolutePath().toString();
        return s.replace(a + "\\", "").replace(a + "/", "").replace(a.replace('\\', '/') + "/", "");
    }
}
