package chunkyard.core.mod;

import java.time.Instant;

import chunkyard.core.server.ServerKind;

/**
 * One version of a modpack, as its catalog offers it.
 *
 * @param project   the modpack it is a version of. Never changes, not even with the name
 * @param number    what its makers call this version. Only good for reading
 * @param minecraft the version of the game that it is for
 * @param page      where people can read about this version
 * @param address   of the file that holds everything about it
 * @param checksum  of that file, SHA-1, SHA-256 or SHA-512
 * @param size      of that file, in bytes
 */
public record ModpackRelease(Source source, String project, String id, String number, Maturity maturity, Instant published,
        String minecraft, ServerKind kind, String page, String address, String checksum, long size) {
}
