package io.github.fabriccompatibilitylayers.gradle;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.Dependency;
import org.gradle.api.artifacts.ExternalModuleDependency;
import org.gradle.api.artifacts.FileCollectionDependency;

/**
 * Puts the jars nested in mod dependencies on the development runtime classpath.
 *
 * <p>Loom strips nested jars when it remaps mod dependencies, so mods such as Mod Remapping API would miss theirs
 * (WFVAIO...) in development, where Unimined used to extract them. Like Fabric Loader does for nested jars, only the
 * highest version of each mod is kept, and none of those the project already depends on directly.
 */
final class NestedModJars {
	private static final List<String> MOD_CONFIGURATIONS = List.of("modApi", "modImplementation", "modRuntimeOnly", "modLocalRuntime");
	private static final List<String> OTHER_CONFIGURATIONS = List.of("api", "implementation", "runtimeOnly");

	private NestedModJars() {
	}

	/**
	 * Must be called before Loom is applied, so that this runs before Loom resolves the mod dependencies.
	 */
	static void register(Project project) {
		project.afterEvaluate(p -> {
			if (p.getState().getFailure() != null) return;

			try {
				List<File> nested = collect(project);

				if (!nested.isEmpty()) {
					project.getDependencies().add("modLocalRuntime", project.files(nested));
				}
			} catch (IOException e) {
				throw new UncheckedIOException("Could not extract the nested jars of the mods of " + project.getPath(), e);
			}
		});
	}

	private static List<File> collect(Project project) throws IOException {
		Path outputDir = project.getLayout().getProjectDirectory().getAsFile().toPath().resolve(".gradle/flf/nested-mods");
		Set<String> directIds = new HashSet<>();
		Map<String, Mod> nested = new LinkedHashMap<>();

		for (File file : resolve(project, OTHER_CONFIGURATIONS)) {
			Mod mod = Mod.read(file.toPath());
			if (mod != null) directIds.add(mod.id);
		}

		List<File> mods = resolve(project, MOD_CONFIGURATIONS);

		for (File file : mods) {
			Mod mod = Mod.read(file.toPath());
			if (mod != null) directIds.add(mod.id);
		}

		for (File file : mods) {
			extract(file.toPath(), outputDir, nested);
		}

		List<File> result = new ArrayList<>();

		for (Mod mod : nested.values()) {
			if (!directIds.contains(mod.id)) result.add(mod.path.toFile());
		}

		return result;
	}

	private static List<File> resolve(Project project, List<String> configurationNames) {
		List<Dependency> dependencies = new ArrayList<>();

		for (String name : configurationNames) {
			Configuration configuration = project.getConfigurations().findByName(name);
			if (configuration == null) continue;

			for (Dependency dependency : configuration.getDependencies()) {
				if (dependency instanceof ExternalModuleDependency || dependency instanceof FileCollectionDependency) {
					dependencies.add(dependency.copy());
				}
			}
		}

		if (dependencies.isEmpty()) return List.of();

		Configuration detached = project.getConfigurations().detachedConfiguration(dependencies.toArray(Dependency[]::new));
		detached.setTransitive(false);
		return new ArrayList<>(detached.resolve());
	}

	private static void extract(Path jar, Path outputDir, Map<String, Mod> nested) throws IOException {
		List<Path> extracted = new ArrayList<>();

		try (ZipFile zip = new ZipFile(jar.toFile())) {
			JsonObject json = Mod.json(zip);
			if (json == null || !json.has("jars")) return;

			for (JsonElement element : json.getAsJsonArray("jars")) {
				String file = element.getAsJsonObject().get("file").getAsString();
				ZipEntry entry = zip.getEntry(file);
				if (entry == null) continue;

				Path output = outputDir.resolve(file.substring(file.lastIndexOf('/') + 1));

				if (!Files.exists(output) || Files.size(output) != entry.getSize()) {
					Files.createDirectories(outputDir);

					try (InputStream in = zip.getInputStream(entry)) {
						Files.copy(in, output, StandardCopyOption.REPLACE_EXISTING);
					}
				}

				extracted.add(output);
			}
		}

		for (Path path : extracted) {
			Mod mod = Mod.read(path);
			if (mod == null) continue;

			Mod previous = nested.get(mod.id);

			if (previous == null || compareVersions(mod.version, previous.version) > 0) {
				nested.put(mod.id, mod);
			}

			extract(path, outputDir, nested);
		}
	}

	/**
	 * Compares the numeric parts of versions in order, enough to choose between versions of the same nested mod.
	 */
	static int compareVersions(String a, String b) {
		String[] left = a.split("[.+-]");
		String[] right = b.split("[.+-]");

		for (int i = 0; i < Math.min(left.length, right.length); i++) {
			int result;

			try {
				result = Integer.compare(Integer.parseInt(left[i]), Integer.parseInt(right[i]));
			} catch (NumberFormatException e) {
				result = left[i].compareTo(right[i]);
			}

			if (result != 0) return result;
		}

		return Integer.compare(left.length, right.length);
	}

	private record Mod(String id, String version, Path path) {
		static Mod read(Path path) throws IOException {
			if (!path.toString().endsWith(".jar") || !Files.isRegularFile(path)) return null;

			try (ZipFile zip = new ZipFile(path.toFile())) {
				JsonObject json = json(zip);
				if (json == null || !json.has("id")) return null;

				return new Mod(json.get("id").getAsString(), json.has("version") ? json.get("version").getAsString() : "0", path);
			}
		}

		static JsonObject json(ZipFile zip) throws IOException {
			ZipEntry entry = zip.getEntry("fabric.mod.json");
			if (entry == null) return null;

			try (InputStreamReader reader = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
				return JsonParser.parseReader(reader).getAsJsonObject();
			}
		}
	}
}
