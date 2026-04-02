package com.dis.config.profile;
import com.dis.common.model.ConnectionProfile;
import java.util.List;
public interface ProfileManager {
    ConnectionProfile getActive();
    void setActive(String profileId);
    void reload();
    List<ConnectionProfile> listAll();
}
