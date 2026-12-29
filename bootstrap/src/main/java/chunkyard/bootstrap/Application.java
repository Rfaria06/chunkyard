package chunkyard.bootstrap;

import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.annotations.QuarkusMain;

@QuarkusMain
public final class Application {

    private Application() {
    }

    public static void main(String... args) {
        // Set in the Dockerfile. Development brings its own database and sign-in provider.
        if (Boolean.getBoolean("chunkyard.container")) {
            String problem = RequiredSettings.fromThisContainer().describeMissing();
            if (!problem.isEmpty()) {
                System.err.println(problem);
                System.exit(1);
            }
        }
        Quarkus.run(args);
    }
}
