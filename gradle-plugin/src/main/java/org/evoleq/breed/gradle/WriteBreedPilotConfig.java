package org.evoleq.breed.gradle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;

@CacheableTask
public abstract class WriteBreedPilotConfig extends DefaultTask {
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,127}");

    @Input
    public abstract Property<String> getProjectId();

    @Input
    public abstract Property<String> getMissionId();

    @Input
    public abstract Property<String> getVerificationContractId();

    @OutputFile
    public abstract RegularFileProperty getOutputFile();

    @TaskAction
    public void writeConfig() throws IOException {
        String project = identifier("projectId", getProjectId().get());
        String mission = identifier("missionId", getMissionId().get());
        String contract = identifier("verificationContractId", getVerificationContractId().get());
        Path file = getOutputFile().get().getAsFile().toPath();
        Files.createDirectories(file.getParent());
        Files.writeString(file, """
            project=%s
            mission=%s
            verificationContract=%s
            runtimeDirectory=/var/lib/breed/state/%s/%s
            """.formatted(project, mission, contract, project, mission));
    }

    private static String identifier(String name, String value) {
        if (!IDENTIFIER.matcher(value).matches() || value.endsWith(".")) {
            throw new GradleException("breed." + name + " must be a valid Breed identifier");
        }
        return value;
    }
}
