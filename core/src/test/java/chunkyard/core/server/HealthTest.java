package chunkyard.core.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.server.Health.Trouble;
import chunkyard.core.server.ServerDay.Crowd;
import chunkyard.core.server.ServerDay.Load;
import chunkyard.core.server.port.ServerRuntime.Usage;

/** A quarter of a minute goes by between two looks, as it does outside of tests. The computer has 8 cores. */
class HealthTest {

    private static final Duration PAUSE = Duration.ofSeconds(15);
    private static final int GIGABYTE = 1 << 30;

    private final Playground ground = new Playground();
    private final HealthWatch watch = new HealthWatch(ground.fleet, ground.runtime, Runnable::run, () -> ground.runtime.now);
    private final ViewServers view = new ViewServers(ground.fleet, ground.access);
    private ServerId server;
    private long moment;

    @BeforeEach
    void startAServer() {
        var others = ground.runtime.answers;
        ground.runtime.answers = (id, line) -> line.equals("time query gametime")
                ? Optional.of("System chat: The game time is " + moment + " tick(s)") : others.apply(id, line);
        ground.runtime.usage = new Usage(Duration.ofHours(5), Duration.ZERO, threads(0, 0), GIGABYTE, 4L * GIGABYTE);
        server = ground.onlineServer("26.4.1");
        watch.look();
    }

    @AfterEach
    void stop() {
        ground.close();
    }

    @Test
    void nobodyKnowsHowItRunsAtFirst() {
        assertThat(health()).isEmpty();
    }

    @Test
    void aServerWithTimeLeftIsLeftAlone() {
        goOn(4, 40, 10, 100);

        assertThat(health()).contains(new Health(40, 13, 1024, 4096, false, 100, Optional.empty()));
        assertThat(ground.typed(server)).doesNotContain("time query gametime");
    }

    @Test
    void aBusyServerIsAskedWhetherItKeepsUp() {
        goOn(4, 85, 10, 100);
        assertThat(ground.typed(server)).contains("time query gametime");
        assertThat(health()).get().matches(health -> health.processor() == 85 && health.speed() == 100)
                .extracting(Health::trouble).isEqualTo(Optional.empty());

        goOn(5, 98, 30, 50);
        assertThat(health()).get().matches(health -> health.speed() == 50)
                .extracting(Health::trouble).isEqualTo(Optional.of(Trouble.PROCESSOR));

        // It still catches up, and that is not the fault of anything else.
        goOn(2, 30, 10, 100);
        assertThat(health()).get().matches(health -> health.speed() == 75)
                .extracting(Health::trouble).isEqualTo(Optional.of(Trouble.PROCESSOR));

        goOn(5, 30, 10, 100);
        assertThat(health()).get().matches(health -> health.speed() == 100)
                .extracting(Health::trouble).isEqualTo(Optional.empty());
        int questions = ground.typed(server).size();
        goOn(2, 30, 10, 100);
        assertThat(ground.typed(server)).hasSize(questions);
    }

    @Test
    void knowsRightAwayWhatTheTroubleIs() {
        goOn(4, 10, 5, 100);
        complain();
        goOn(2, 98, 20, 50);

        assertThat(health()).get().matches(health -> health.processor() == 54)
                .extracting(Health::trouble).isEqualTo(Optional.of(Trouble.PROCESSOR));
    }

    @Test
    void whoeverSpendsTheTimeOnCleaningNeedsMemory() {
        complain();
        goOn(3, 21, 576, 20);

        assertThat(health()).get().matches(Health::memoryShort)
                .extracting(Health::trouble).isEqualTo(Optional.of(Trouble.MEMORY));
    }

    @Test
    void aServerCanWaitForTheComputer() {
        complain();
        goOn(3, 20, 1, 60);
        assertThat(health()).get().extracting(Health::trouble).isEqualTo(Optional.of(Trouble.COMPUTER));

        // Nobody has to notice the last bit, but it has to be over before it counts as over.
        goOn(1, 20, 1, 100);
        assertThat(health()).get().extracting(Health::trouble).isEqualTo(Optional.of(Trouble.COMPUTER));
        goOn(4, 20, 1, 100);
        assertThat(health()).get().extracting(Health::trouble).isEqualTo(Optional.empty());
    }

    @Test
    void aPausedServerDoesNotStruggle() {
        complain();
        goOn(3, 20, 1, 60);
        ground.print(server, "Server empty for 60 seconds, pausing");
        Playground.await(() -> ground.fleet.now(server).status().paused());
        int questions = ground.typed(server).size();
        goOn(2, 0, 0, 0);

        assertThat(health()).get().extracting(Health::trouble).isEqualTo(Optional.empty());
        assertThat(ground.typed(server)).hasSize(questions);
    }

    @Test
    void memoryIsShortBeforeTheServerIsEnded() {
        use(10, 0);
        Usage now = ground.runtime.usage;
        ground.runtime.usage = new Usage(now.clock(), now.processor(), now.threads(), now.mostMemory() / 100 * 98,
                now.mostMemory());
        watch.look();

        assertThat(health()).get().matches(Health::memoryShort).extracting(Health::trouble).isEqualTo(Optional.empty());
    }

    @Test
    void everyRunBeginsAnew() {
        goOn(4, 90, 0, 100);
        assertThat(health()).isPresent();
        ground.stop(server);
        assertThat(health()).isEmpty();
        watch.look();

        ground.start(server);
        assertThat(health()).isEmpty();
        ground.runtime.usage = new Usage(ground.runtime.usage.clock(), Duration.ZERO, threads(0, 0), GIGABYTE, GIGABYTE);
        watch.look();
        goOn(1, 10, 0, 100);
        assertThat(health()).get().extracting(Health::processor).isEqualTo(10);
    }

    @Test
    void remembersADay() {
        ground.print(server, "Mika joined the game");
        Playground.await(() -> !view.day(ground.alex, server).crowds().isEmpty());
        var joined = ground.runtime.now;
        goOn(8, 20, 0, 100);
        ground.print(server, "Mika left the game");
        Playground.await(() -> view.day(ground.alex, server).crowds().size() == 2);

        ServerDay day = view.day(ground.alex, server);
        assertThat(day.crowds()).containsExactly(new Crowd(joined, 1), new Crowd(joined.plus(PAUSE.multipliedBy(8)), 0));
        // Once a minute, from the first time that anything was known.
        assertThat(day.loads()).containsExactly(new Load(joined.plus(PAUSE), 20, 1024),
                new Load(joined.plus(PAUSE.multipliedBy(5)), 20, 1024));

        ground.runtime.now = ground.runtime.now.plus(Duration.ofDays(1)).plusSeconds(1);
        assertThat(view.day(ground.alex, server).loads()).isEmpty();
        assertThat(view.day(ground.alex, server).crowds()).extracting(Crowd::players).containsExactly(0);
        Playground.assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> view.day(ground.robin, server));
    }

    private void complain() {
        ground.runtime.runs.get(server).prints("[12:00:00] [Server thread/WARN]: Can't keep up! Is the server overloaded? "
                + "Running 2105ms or 42 ticks behind");
        Playground.await(() -> ground.fleet.lastComplaint(server).isPresent());
    }

    private Optional<Health> health() {
        return ground.fleet.now(server).health();
    }

    /**
     * @param game     how busy the game is, in percent of one core
     * @param cleaning how busy Java is with its memory, in percent of one core
     * @param speed    how fast time goes by in the game, in percent
     */
    private void goOn(int looks, int game, int cleaning, int speed) {
        for (int look = 0; look < looks; look++) {
            use(game, cleaning);
            moment += PAUSE.toSeconds() * 20 * speed / 100;
            watch.look();
        }
    }

    private void use(int game, int cleaning) {
        Usage before = ground.runtime.usage;
        List<Usage.Thread> threads = new ArrayList<>();
        threads.add(more(before.threads().get(0), game));
        threads.add(more(before.threads().get(1), cleaning));
        threads.add(before.threads().get(2));
        // Something else is always busy as well, with as much as half a core.
        ground.runtime.usage = new Usage(before.clock().plus(PAUSE),
                before.processor().plus(share(game + cleaning + (game == 0 ? 0 : 50))), threads, before.memory(),
                before.mostMemory());
        ground.runtime.now = ground.runtime.now.plus(PAUSE);
    }

    private static Usage.Thread more(Usage.Thread before, int percent) {
        return new Usage.Thread(before.id(), before.name(), before.processor().plus(share(percent)));
    }

    private static Duration share(int percent) {
        return PAUSE.multipliedBy(percent).dividedBy(100);
    }

    /** Paper has two threads with the same name, and only one of them does anything. */
    private static List<Usage.Thread> threads(int game, int cleaning) {
        return List.of(new Usage.Thread(69, "Server thread", Duration.ofSeconds(game)),
                new Usage.Thread(12, "GC Thread#0", Duration.ofSeconds(cleaning)),
                new Usage.Thread(114, "Server thread", Duration.ZERO));
    }
}
