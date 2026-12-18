package skinemsya.vse.ru.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ChangelogIncludesTest {

    private static final Pattern INCLUDE = Pattern.compile("include\\s+file=\"([^\"]+)\"");

    @Test
    void everyIncludedChangelogFileIsOnTheClasspath() throws Exception {
        String master = read("db/changelog/db.changelog-master.xml");
        Matcher matcher = INCLUDE.matcher(master);
        List<String> missing = new ArrayList<>();
        int includes = 0;
        while (matcher.find()) {
            includes++;
            String path = matcher.group(1);
            if (ChangelogIncludesTest.class.getClassLoader().getResource(path) == null) {
                missing.add(path);
            }
        }
        assertThat(includes).isGreaterThan(0);
        assertThat(missing).isEmpty();
    }

    private static String read(String path) throws Exception {
        try (InputStream input = ChangelogIncludesTest.class.getClassLoader().getResourceAsStream(path)) {
            assertThat(input).isNotNull();
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
