package com.dis.config.loader;
import com.dis.common.exceptions.ConfigException;
import com.dis.common.model.ConnectionProfile;
import com.dis.config.encryption.CredentialEncryptor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.List;
/** SnakeYAML-based ConnectionProfileLoader. Decrypts passwords inline. */
@Slf4j
@Component
@RequiredArgsConstructor
public class YamlConnectionProfileLoader implements ConnectionProfileLoader {
    private final CredentialEncryptor encryptor;
    @Override
    public List<ConnectionProfile> loadAll(String profilesDirectory) {
        // TODO: scan *.yml files, parse with SnakeYAML, decrypt passwords
        throw new UnsupportedOperationException("TODO: YamlConnectionProfileLoader.loadAll");
    }
    @Override
    public ConnectionProfile loadById(String id, String profilesDirectory) {
        return loadAll(profilesDirectory).stream()
            .filter(p -> p.id().equals(id)).findFirst()
            .orElseThrow(() -> new ConfigException("Profile not found: " + id));
    }
}
