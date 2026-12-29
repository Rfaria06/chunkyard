package chunkyard.core.setting.port;

import java.util.List;

import chunkyard.core.server.ServerId;
import chunkyard.core.setting.SettingChange;

public interface SettingChanges {

    void add(ServerId server, SettingChange change);

    /** Newest first. */
    List<SettingChange> of(ServerId server, int most);
}
