package chunkyard.bootstrap;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.belongToAnyOf;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMembers;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLConnection;
import java.net.UnixDomainSocketAddress;

import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import chunkyard.core.UseCase;
import chunkyard.core.account.AccessBook;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Chronicle;
import chunkyard.core.activity.Diary;
import chunkyard.core.arrival.Unpacking;
import chunkyard.core.backup.ArchiveWork;
import chunkyard.core.backup.BackupPlan;
import chunkyard.core.backup.BackupVault;
import chunkyard.core.backup.BackupWork;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.backup.Timetable;
import chunkyard.core.job.JobRunner;
import chunkyard.core.server.JoinKey;
import chunkyard.core.mod.ModCatalogs;
import chunkyard.core.mod.ModChanges;
import chunkyard.core.mod.ModMover;
import chunkyard.core.mod.ModShelf;
import chunkyard.core.mod.ModUpdates;
import chunkyard.core.mod.ModpackCatalogs;
import chunkyard.core.mod.ModpackInstaller;
import chunkyard.core.mod.ModpackNews;
import chunkyard.core.player.PlayerBook;
import chunkyard.core.server.HealthWatch;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.setting.GameRules;
import chunkyard.core.upgrade.UpgradeScout;
import chunkyard.core.upgrade.UpgradeWatch;
import chunkyard.core.world.WorldShelf;

/** The rules from the plan. A new adapter falls under them by its package, and only the inbound ones are listed. */
@AnalyzeClasses(packages = "chunkyard")
class ArchitectureTest {

    private static final String[] INBOUND_ADAPTERS = {"chunkyard.adapter.login..", "chunkyard.adapter.rest.."};
    private static final String TECHNOLOGY = "(?i).*(docker|container|kubernetes|postgres).*";

    @ArchTest
    static final ArchRule theCoreDependsOnlyOnTheJdkAndItself = classes()
            .that().resideInAPackage("chunkyard.core..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("chunkyard.core..", "java..");

    /** The JDK alone is enough to reach Docker, a database or a disk, so these parts of it are off limits too. */
    @ArchTest
    static final ArchRule theCoreReachesTheOutsideOnlyThroughItsPorts = noClasses()
            .that().resideInAPackage("chunkyard.core..")
            .should().dependOnClassesThat(
                    resideInAnyPackage("java.net.http..", "java.nio.channels..", "java.nio.file..", "java.sql..", "javax..")
                            .or(belongToAnyOf(Process.class, ProcessBuilder.class, Runtime.class, URLConnection.class,
                                    Socket.class, ServerSocket.class, UnixDomainSocketAddress.class, File.class,
                                    FileInputStream.class, FileOutputStream.class, RandomAccessFile.class)));

    /** A port that speaks of containers only fits Docker. Other ways to run a server have to fit behind it as well. */
    @ArchTest
    static final ArchRule theCoreNamesNoTechnology = noClasses()
            .that().resideInAPackage("chunkyard.core..")
            .should().haveNameMatching(TECHNOLOGY);

    @ArchTest
    static final ArchRule nothingInsideTheCoreNamesATechnology = noMembers()
            .that().areDeclaredInClassesThat().resideInAPackage("chunkyard.core..")
            .should().haveNameMatching(TECHNOLOGY);

    @ArchTest
    static final ArchRule adaptersNeverDependOnEachOther = slices()
            .matching("chunkyard.adapter.(*)..")
            .should().notDependOnEachOther();

    @ArchTest
    static final ArchRule inboundAdaptersNeverUseAnOutboundPort = noClasses()
            .that().resideInAnyPackage(INBOUND_ADAPTERS)
            .should().dependOnClassesThat().resideInAPackage("chunkyard.core..port..");

    /** These check no permissions, so whoever used them directly would get around them. */
    @ArchTest
    static final ArchRule adaptersOnlyReachTheirWorkThroughUseCases = noClasses()
            .that().resideInAPackage("chunkyard.adapter..")
            .should().dependOnClassesThat().belongToAnyOf(ServerFleet.class, HealthWatch.class, JobRunner.class, BackupVault.class,
                    Timetable.class, PlayerBook.class, GameRules.class, WorldShelf.class, SafetyNet.class, ServerPrograms.class,
                    ModShelf.class, ModUpdates.class, ModChanges.class, ModMover.class, ModCatalogs.class,
                    ModpackCatalogs.class,
                    ModpackInstaller.class, ModpackNews.class, UpgradeScout.class, UpgradeWatch.class, AccessBook.class,
                    Diary.class, Chronicle.class, BackupWork.class, ArchiveWork.class, BackupPlan.class, Unpacking.class);

    @ArchTest
    static final ArchRule onlyTheBootstrapModuleKnowsTheAdapters = noClasses()
            .that().resideOutsideOfPackages("chunkyard.bootstrap..", "chunkyard.adapter..")
            .should().dependOnClassesThat().resideInAPackage("chunkyard.adapter..");

    @ArchTest
    static final ArchRule nothingDependsOnTheBootstrapModule = noClasses()
            .that().resideOutsideOfPackage("chunkyard.bootstrap..")
            .should().dependOnClassesThat(resideInAPackage("chunkyard.bootstrap.."));

    /** Without this, a use case could forget its permission check, and REST and MCP would both let it through. */
    @ArchTest
    static final ArchRule everyUseCaseKnowsWhoIsAsking = methods()
            .that().areDeclaredInClassesThat().areAnnotatedWith(UseCase.class)
            .and().arePublic()
            .should(takeAnActorFirstOrFindOneOut());

    /** A friend who only has a join link is no Actor, and the key in the link is what they are asked for instead. */
    private static ArchCondition<JavaMethod> takeAnActorFirstOrFindOneOut() {
        return new ArchCondition<>("take an Actor or a JoinKey as the first parameter, or return an Actor") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                boolean takesOne = !method.getRawParameterTypes().isEmpty()
                        && (method.getRawParameterTypes().getFirst().isEquivalentTo(Actor.class)
                                || method.getRawParameterTypes().getFirst().isEquivalentTo(JoinKey.class));
                boolean returnsActor = method.getRawReturnType().isEquivalentTo(Actor.class);
                events.add(new SimpleConditionEvent(method, takesOne || returnsActor,
                        method.getDescription() + " does not say who is asking"));
            }
        };
    }
}
