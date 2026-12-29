package chunkyard.adapter.persistence;

import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import chunkyard.core.installation.port.Settings;

@ApplicationScoped
class DatabaseSettings implements Settings {

    private final EntityManager entityManager;

    DatabaseSettings(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public Optional<String> get(String name) {
        return Optional.ofNullable(entityManager.find(SettingEntity.class, name)).map(setting -> setting.value);
    }

    @Override
    @Transactional
    public void set(String name, String value) {
        SettingEntity setting = new SettingEntity();
        setting.name = name;
        setting.value = value;
        entityManager.merge(setting);
    }
}
