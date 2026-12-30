package chunkyard.core.activity;

import static chunkyard.core.Playground.await;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.Playground;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.Topic;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.server.LogLines;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.port.ServerRuntime.RunEnd;

class ActivityTest {

    private static final ActivityFilter EVERYTHING = new ActivityFilter(Optional.empty(), false, Optional.empty(),
            Optional.empty(), Optional.empty());

    private final Playground ground = new Playground();
    private final ViewActivity activity = new ViewActivity(ground.activities, ground.diary, ground.access);

    ActivityTest() {
        ground.fleet.listen(new Chronicle(ground.diary, ground.fleet));
    }

    @AfterEach
    void close() {
        ground.close();
    }

    @Test
    void whatHappensOnAServerIsWrittenDownOnce() {
        ServerId server = ground.onlineServer("26.4.1");
        ground.runtime.now = ground.runtime.now.plusSeconds(10);
        ground.print(server, "Mika[/127.0.0.1:1] logged in with entity id 7 at (0, 0, 0)");
        ground.print(server, "Mika joined the game");
        await(() -> ground.activities.whats().contains(What.JOINED));
        ground.runtime.now = ground.runtime.now.plusSeconds(10);
        ground.print(server, "Mika lost connection: Disconnected");
        ground.print(server, "Mika left the game");
        await(() -> ground.activities.whats().contains(What.LEFT));

        // Chunkyard starts again and reads everything that the server has printed once more.
        ground.runtime.now = Playground.START.plusSeconds(15);
        ground.fleet.resume(Set.of());
        await(() -> ground.state(server) == ServerState.ONLINE);

        assertThat(ground.activities.whats()).containsExactly(What.SERVER_CREATED, What.JOINED, What.LEFT);
        assertThat(ground.activities.last(What.LEFT).by()).contains("Mika");
        assertThat(ground.activities.last(What.LEFT).at()).isEqualTo(Playground.START.plusSeconds(20));
    }

    @Test
    void aCrashIsWrittenDownWithTheReason() {
        ServerId server = ground.onlineServer("26.4.1");

        ground.runtime.runs.get(server).end(RunEnd.FAILED);
        await(() -> ground.state(server) == ServerState.STARTING);
        ground.runtime.runs.get(server).prints(LogLines.DONE);
        await(() -> ground.state(server) == ServerState.ONLINE);
        ground.restart(server);

        assertThat(ground.activities.whats()).containsExactly(What.SERVER_CREATED, What.FAILED, What.RESTARTED);
        assertThat(ground.activities.last(What.FAILED).after()).isEqualTo("SERVER_CRASHED");
        assertThat(ground.activities.last(What.FAILED).by()).isEmpty();
    }

    @Test
    void somebodyLooksForWhatTheyWantToKnow() {
        ServerId server = ground.stoppedServer("26.4.1");
        ServerId other = ground.stoppedServer("26.4.1");
        assertThat(activity.people(ground.alex)).containsExactly("alex");
        ground.runtime.now = ground.runtime.now.plus(Duration.ofHours(1));
        ground.start(server);

        assertThat(whats(ground.alex, new ActivityFilter(Optional.of("alex"), false, Optional.of(Set.of(server)),
                Optional.of(Topic.CHANGES), Optional.empty())))
                .containsExactly(What.STARTED, What.STOPPED, What.SERVER_CREATED);
        assertThat(whats(ground.alex, new ActivityFilter(Optional.empty(), false, Optional.of(Set.of(server)),
                Optional.empty(), Optional.of(ground.runtime.now)))).containsExactly(What.STOPPED, What.SERVER_CREATED);
        assertThat(whats(ground.alex, new ActivityFilter(Optional.empty(), true, Optional.empty(), Optional.empty(),
                Optional.empty()))).isEmpty();
        assertThat(activity.find(ground.robin, EVERYTHING)).isEmpty();
        Actor helper = new Actor(ground.robin.id(), "robin", false, Set.of(other));
        assertThat(activity.find(helper, EVERYTHING)).hasSize(2)
                .allSatisfy(one -> assertThat(one.server()).contains(other));
        assertThat(activity.find(helper, new ActivityFilter(Optional.empty(), false, Optional.of(Set.of(server)),
                Optional.empty(), Optional.empty()))).isEmpty();
    }

    @Test
    void whoeverIsAllowedToHearsAboutItAtOnce() {
        ServerId server = ground.stoppedServer("26.4.1");
        List<What> heard = new ArrayList<>();
        List<What> heardByRobin = new ArrayList<>();
        Runnable stop = activity.watch(ground.alex, one -> heard.add(one.what()));
        activity.watch(ground.robin, one -> heardByRobin.add(one.what()));

        ground.controlServer.renewJoinLink(ground.alex, server);
        stop.run();
        ground.controlServer.renewJoinLink(ground.alex, server);

        assertThat(heard).containsExactly(What.JOIN_LINK_RENEWED);
        assertThat(heardByRobin).isEmpty();
    }

    @Test
    void aYearIsEnough() {
        ground.stoppedServer("26.4.1");
        ground.runtime.now = ground.runtime.now.plus(Duration.ofDays(400));
        ground.diary.forgetOld();
        assertThat(activity.find(ground.alex, EVERYTHING)).isEmpty();
    }

    private List<What> whats(Actor actor, ActivityFilter filter) {
        return activity.find(actor, filter).stream().map(Activity::what).toList();
    }
}
