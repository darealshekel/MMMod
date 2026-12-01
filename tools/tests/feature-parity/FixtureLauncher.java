package qa;

import java.io.PrintWriter;
import java.nio.file.Path;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;

public class FixtureLauncher {
    public static void main(String[] args) throws Exception {
        Path archive = Path.of(args[0]).toRealPath();
        for (int i = 2; i < args.length; i++) {
            Class<?> subject = Class.forName(args[i], false, FixtureLauncher.class.getClassLoader());
            Path origin = Path.of(subject.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (!archive.equals(origin.toRealPath())) throw new AssertionError("wrong origin: " + origin);
        }
        var listener = new SummaryGeneratingListener();
        var request = LauncherDiscoveryRequestBuilder.request()
                .selectors(DiscoverySelectors.selectClass(args[1])).build();
        LauncherFactory.create().execute(request, listener);
        var result = listener.getSummary();
        var out = new PrintWriter(System.out, true);
        result.printFailuresTo(out);
        long passed = result.getTestsSucceededCount();
        if (result.getTotalFailureCount() != 0 || passed == 0 || passed != result.getTestsFoundCount())
            System.exit(1);
        System.out.println("PACKAGED_FIXTURES_PASS " + passed);
    }
}
