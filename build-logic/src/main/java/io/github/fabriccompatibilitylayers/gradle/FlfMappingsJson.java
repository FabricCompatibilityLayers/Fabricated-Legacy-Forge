package io.github.fabriccompatibilitylayers.gradle;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import net.fabricmc.loom.api.mappings.layered.MappingsNamespace;
import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.tree.MappingTree;
import net.fabricmc.mappingio.tree.MemoryMappingTree;

/**
 * Builds the {@code flf:mappings} custom value of a fabric.mod.json, which PortingHelper reads at runtime to map
 * names from the project's named namespace to official ones.
 *
 * <p>The fabric.mod.json holds {@code "flf:dummy1": "${flf_mappings}"}, as a JSON object cannot be expanded into
 * a template that must stay valid JSON; the value returned here closes that string, adds the object as a sibling
 * and opens another dummy string.
 */
final class FlfMappingsJson {
	private FlfMappingsJson() {
	}

	/**
	 * @param entries comma separated {@code <class>} or {@code <class>.<field>} names, in the named namespace
	 */
	static String create(Path mappings, String entries) throws IOException {
		if (entries.isBlank()) return "{}";

		MemoryMappingTree tree = new MemoryMappingTree();
		MappingReader.read(mappings, tree);
		int named = tree.getNamespaceId(MappingsNamespace.NAMED.toString());
		int official = tree.getNamespaceId(MappingsNamespace.OFFICIAL.toString());

		Map<String, String> result = new LinkedHashMap<>();

		for (String entry : entries.split(",")) {
			entry = entry.trim();
			int dot = entry.indexOf('.');
			int parenthesis = entry.indexOf('(');
			String className = dot > 0 ? entry.substring(0, dot) : entry;
			MappingTree.ClassMapping mappedClass = tree.getClass(className, named);
			String officialClass = mappedClass != null ? mappedClass.getName(official) : className;

			if (dot > 0) {
				if (parenthesis > 0) {
					String methodName = entry.substring(dot + 1, parenthesis);
					String methodDesc = entry.substring(parenthesis);

					String officialMethod = methodName;
					String officialDesc = methodDesc;

					if (mappedClass != null) {
						for (MappingTree.MethodMapping method : mappedClass.getMethods()) {
							if (methodName.equals(method.getName(named)) && methodDesc.equals(method.getDesc(named))) {
								officialMethod = method.getName(official);
								officialDesc = method.getDesc(official);
								break;
							}
						}
					}

					result.put(entry, officialMethod + officialDesc);
				} else {
					String fieldName = entry.substring(dot + 1);
					String officialField = fieldName;

					if (mappedClass != null) {
						for (MappingTree.FieldMapping field : mappedClass.getFields()) {
							if (fieldName.equals(field.getName(named))) {
								officialField = field.getName(official);
								break;
							}
						}
					}

					result.put(entry, officialClass + "." + officialField);
				}
			} else {
				result.put(entry, officialClass);
			}
		}

		String json = result.entrySet().stream()
				.map(e -> quote(e.getKey()) + ":" + quote(e.getValue()))
				.collect(Collectors.joining(",", "{", "}"));
		return "\", \"flf:mappings\": " + json + ", \"dummy\": \"";
	}

	private static String quote(String value) {
		return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
	}
}
