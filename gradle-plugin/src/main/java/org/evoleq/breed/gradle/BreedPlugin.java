package org.evoleq.breed.gradle;

import org.gradle.api.Plugin;
import org.gradle.api.Project;

public final class BreedPlugin implements Plugin<Project> {
    @Override
    public void apply(Project project) {
        BreedExtension breed = project.getExtensions().create("breed", BreedExtension.class);
        project.getTasks().register("writeBreedPilotConfig", WriteBreedPilotConfig.class, task -> {
            task.setGroup("breed");
            task.setDescription("Write the mission configuration for the Breed MCP pilot.");
            task.getProjectId().set(breed.getProjectId());
            task.getMissionId().set(breed.getMissionId());
            task.getVerificationContractId().set(breed.getVerificationContractId());
            task.getOutputFile().convention(project.getLayout().getBuildDirectory().file("breed/pilot.properties"));
        });
    }
}
