package chunkyard.core.installation;

import java.util.Optional;
import java.util.OptionalInt;

import chunkyard.core.ErrorCode;

/**
 * Whether this computer has everything to run servers.
 *
 * @param problem      why no server can run here. Empty if they can
 * @param memory       of the computer, in megabytes. Empty if nobody can tell because of the problem
 * @param freeSpace    on the disk with the servers, in bytes
 * @param besideWorlds whether one broken disk would take the worlds and their backups. Empty if nobody can reach the place for
 *                     backups
 * @param curseForge   whether mods and modpacks can come from CurseForge as well
 */
public record Readiness(Optional<ErrorCode> problem, OptionalInt memory, long freeSpace, Optional<Boolean> besideWorlds,
        boolean curseForge) {
}
