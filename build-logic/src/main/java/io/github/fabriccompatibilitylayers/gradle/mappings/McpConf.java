package io.github.fabriccompatibilitylayers.gradle.mappings;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads the MCP data files Forge bundles in its source zip ({@code fml/conf}).
 */
final class McpConf {
	private McpConf() {
	}

	/**
	 * A line of {@code joined.exc}: {@code <srg owner>.<srg name><srg desc>=<exceptions>|<parameters>}.
	 *
	 * @param exceptions the SRG names of the exceptions the method declares
	 * @param params     the SRG names of the method's parameters, {@code p_<method id or name>_<lv index>_}
	 */
	record Exc(String owner, String name, String desc, List<String> exceptions, List<String> params) {
	}

	static String read(ZipFile zip, String name) throws IOException {
		// Forge's source zip holds them under forge/fml/conf, MCP's under conf
		ZipEntry found = null;

		for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements(); ) {
			ZipEntry entry = entries.nextElement();

			if (entry.getName().endsWith("conf/" + name) && (found == null || entry.getName().length() < found.getName().length())) {
				found = entry;
			}
		}

		if (found == null) {
			throw new IOException("No conf/" + name + " in " + zip.getName());
		}

		try (InputStream in = zip.getInputStream(found)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/**
	 * SRG class name -> official class name, from the {@code CL:} lines of {@code joined.srg}.
	 */
	static Map<String, String> srgToOfficialClasses(String srg) {
		Map<String, String> classes = new HashMap<>();

		for (String line : srg.split("\r?\n")) {
			String[] parts = line.trim().split("\\s+");
			if (parts[0].equals("CL:")) classes.put(parts[2], parts[1]);
		}

		return classes;
	}

	static List<Exc> readExc(String exc) {
		List<Exc> entries = new ArrayList<>();

		for (String line : exc.split("\r?\n")) {
			int equals = line.indexOf('=');
			if (line.isBlank() || line.startsWith("#") || equals < 0) continue;

			String member = line.substring(0, equals);
			int dot = member.lastIndexOf('.', member.indexOf('('));
			int paren = member.indexOf('(');
			if (dot < 0 || paren < 0) continue;

			String[] values = line.substring(equals + 1).split("\\|", -1);
			entries.add(new Exc(member.substring(0, dot), member.substring(dot + 1, paren), member.substring(paren),
					split(values[0]), values.length > 1 ? split(values[1]) : List.of()));
		}

		return entries;
	}

	/**
	 * Maps the class names of a descriptor, keeping those {@code classes} does not have.
	 */
	static String mapDesc(String desc, Map<String, String> classes) {
		StringBuilder mapped = new StringBuilder(desc.length());

		for (int i = 0; i < desc.length(); i++) {
			char c = desc.charAt(i);
			mapped.append(c);

			if (c == 'L') {
				int end = desc.indexOf(';', i);
				String name = desc.substring(i + 1, end);
				mapped.append(classes.getOrDefault(name, name)).append(';');
				i = end;
			}
		}

		return mapped.toString();
	}

	private static List<String> split(String list) {
		return list.isEmpty() ? List.of() : List.of(list.split(","));
	}
}
