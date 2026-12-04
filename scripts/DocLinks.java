import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks every relative Markdown link of the repository (0.17.2): the target file or folder must exist and, for a
 * link into a Markdown file, the anchor must match a heading (GitHub slug rules, duplicate suffixes) or an explicit
 * {@code <a id>}/{@code <a name>}. External links (scheme or absolute path) and links inside code fences are ignored.
 *
 * <p>Usage: {@code java scripts/DocLinks.java <repository root>}; exit code 1 lists every broken link.
 */
public final class DocLinks {
    private static final Set<String> SKIP = Set.of(".git", "build", "run", ".gradle", "node_modules", "libs", "dist");
    private static final Pattern FENCE = Pattern.compile("^\\s*(```|~~~)");
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.*?)\\s*#*\\s*$");
    private static final Pattern LINK = Pattern.compile("\\]\\(<?([^)\\s>]+)>?(?:\\s+\"[^\"]*\")?\\)");
    private static final Pattern EXPLICIT = Pattern.compile("<a\\s+(?:id|name)=\"([^\"]+)\"");
    private static final Pattern INLINE_LINK = Pattern.compile("\\[([^\\]]*)\\]\\([^)]*\\)");

    private final Map<Path, Set<String>> anchors = new HashMap<>();

    public static void main(String[] args) throws IOException {
        Path root = Path.of(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize();
        List<String> broken = new DocLinks().check(root);
        if (!broken.isEmpty()) {
            broken.forEach(b -> System.err.println("DocLinks: " + b));
            System.err.println("DocLinks: " + broken.size() + " broken link(s)");
            System.exit(1);
        }
        System.out.println("DocLinks: every relative Markdown link resolves (files and anchors).");
    }

    List<String> check(Path root) throws IOException {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(p -> p.toString().endsWith(".md"))
                .filter(p -> root.relativize(p).getNameCount() == 1 || !skipped(root.relativize(p)))
                .forEach(files::add);
        }
        List<String> broken = new ArrayList<>();
        for (Path file : files) {
            boolean fenced = false;
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (FENCE.matcher(line).find()) { fenced = !fenced; continue; }
                if (fenced) continue;
                Matcher m = LINK.matcher(line);
                while (m.find()) {
                    String target = m.group(1);
                    if (target.matches("^[a-zA-Z][a-zA-Z0-9+.-]*:.*") || target.startsWith("/")) continue;
                    int hash = target.indexOf('#');
                    String path = hash < 0 ? target : target.substring(0, hash);
                    String anchor = hash < 0 ? "" : target.substring(hash + 1);
                    Path resolved = path.isEmpty() ? file : file.getParent().resolve(decode(path)).normalize();
                    String where = root.relativize(file) + ":" + (i + 1) + ": " + target;
                    if (!Files.exists(resolved)) { broken.add(where + " (missing file)"); continue; }
                    if (!anchor.isEmpty() && resolved.toString().endsWith(".md")
                        && !anchorsOf(resolved).contains(decode(anchor).toLowerCase())) {
                        broken.add(where + " (missing anchor)");
                    }
                }
            }
        }
        return broken;
    }

    private static boolean skipped(Path relative) {
        for (Path part : relative) if (SKIP.contains(part.toString())) return true;
        return false;
    }

    private static String decode(String s) {
        return java.net.URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    private Set<String> anchorsOf(Path file) throws IOException {
        Set<String> cached = anchors.get(file);
        if (cached != null) return cached;
        Set<String> result = new HashSet<>();
        Map<String, Integer> seen = new HashMap<>();
        boolean fenced = false;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (FENCE.matcher(line).find()) { fenced = !fenced; continue; }
            if (fenced) continue;
            Matcher e = EXPLICIT.matcher(line);
            while (e.find()) result.add(e.group(1).toLowerCase());
            Matcher h = HEADING.matcher(line);
            if (!h.matches()) continue;
            String base = slug(h.group(2));
            int n = seen.merge(base, 1, Integer::sum) - 1;
            result.add(n == 0 ? base : base + "-" + n);
        }
        anchors.put(file, result);
        return result;
    }

    /** GitHub heading slug: link text only, no tags or backticks, lower case, punctuation dropped, spaces to dashes. */
    static String slug(String heading) {
        String text = INLINE_LINK.matcher(heading).replaceAll("$1").replaceAll("<[^>]+>", "").replace("`", "")
            .toLowerCase();
        StringBuilder out = new StringBuilder();
        text.codePoints().forEach(cp -> {
            int type = Character.getType(cp);
            boolean keep = cp == ' ' || cp == '-' || Character.isLetterOrDigit(cp)
                || type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK || type == Character.LETTER_NUMBER || type == Character.OTHER_NUMBER
                || type == Character.CONNECTOR_PUNCTUATION;
            if (keep) out.appendCodePoint(cp == ' ' ? '-' : cp);
        });
        return out.toString();
    }
}
