package org.evoleq.breed.gradle;

import org.gradle.api.provider.Property;

public abstract class BreedExtension {
    public abstract Property<String> getProjectId();
    public abstract Property<String> getMissionId();
    public abstract Property<String> getVerificationContractId();
}
