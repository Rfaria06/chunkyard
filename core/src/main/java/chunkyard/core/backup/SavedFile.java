package chunkyard.core.backup;

import chunkyard.core.server.port.ServerFolders.ServerFile;

/** @param content the SHA-256 of what is in the file, which is also the name under which the content is stored */
record SavedFile(ServerFile file, String content) {
}
