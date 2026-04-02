package com.dis.config.profile;
import com.dis.common.exceptions.ConfigException;
import com.dis.common.model.ConnectionProfile;
import com.dis.config.loader.ConnectionProfileLoader;
import com.dis.config.model.ProfilesConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
/** Thread-safe default ProfileManager. Uses AtomicReference for active profile. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DefaultProfileManager implements ProfileManager {
    private final ConnectionProfileLoader loader;
    private final ProfilesConfig config;
    private final CopyOnWriteArrayList<ConnectionProfile> profiles = new CopyOnWriteArrayList<>();
    private final AtomicReference<ConnectionProfile> activeProfile = new AtomicReference<>();
    @Override
    public ConnectionProfile getActive() {
        ConnectionProfile active = activeProfile.get();
        if (active == null) throw new ConfigException("No active connection profile set");
        return active;
    }
    @Override
    public void setActive(String profileId) {
        ConnectionProfile found = profiles.stream().filter(p -> p.id().equals(profileId)).findFirst()
            .orElseThrow(() -> new ConfigException("Profile not found: " + profileId));
        activeProfile.set(found);
        log.info("Active profile switched to: {}", profileId);
    }
    @Override
    public void reload() {
        List<ConnectionProfile> loaded = loader.loadAll(config.profilesDir());
        profiles.clear();
        profiles.addAll(loaded);
        log.info("Reloaded {} profiles", loaded.size());
        if (config.activeProfile() != null) {
            profiles.stream().filter(p -> p.id().equals(config.activeProfile()))
                .findFirst().ifPresent(activeProfile::set);
        }
    }
    @Override
    public List<ConnectionProfile> listAll() { return List.copyOf(profiles); }
}
