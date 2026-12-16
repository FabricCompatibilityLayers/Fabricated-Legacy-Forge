package io.github.fabriccompatibilitylayers.gradle.mappings;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.gradle.api.logging.Logger;
import org.objectweb.asm.ClassReader;

import net.fabricmc.loom.api.mappings.layered.MappingLayer;
import net.fabricmc.loom.api.mappings.layered.MappingsNamespace;
import net.fabricmc.mappingio.MappedElementKind;
import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.MappingVisitor;
import net.fabricmc.mappingio.tree.MappingTree;
import net.fabricmc.mappingio.tree.MemoryMappingTree;

/**
 * Reads the MCP data Forge bundles in its source zip ({@code fml/conf}) into Calamus based mappings.
 *
 * <p>Ploceus' own Forge MCP layer cannot be used: it only exposes MCP names, dropping members MCP did not name,
 * and the FML subproject is written against the raw SRG names.
 */
public record ForgeMcpMappingsLayer(Supplier<MemoryMappingTree> intermediaryTree, List<Path> minecraftJars, Path forgeSrc,
		Path stubs, boolean mcpNames, Logger logger) implements MappingLayer {
	private static final String INTERMEDIARY = MappingsNamespace.INTERMEDIARY.toString();
	private static final String OFFICIAL = MappingsNamespace.OFFICIAL.toString();
	private static final String NAMED = MappingsNamespace.NAMED.toString();
	// Destination namespace ids of the tree this layer builds
	private static final int OFFICIAL_ID = 0;
	private static final int NAMED_ID = 1;

	private static final Pattern PARAM = Pattern.compile("p_(\\d+)_(\\d+)_");
	private static final String ARGO_PACKAGE = "argo/";
	private static final String RELOCATED_PREFIX = "relocated/";

	@Override
	public MappingsNamespace getSourceNamespace() {
		return MappingsNamespace.INTERMEDIARY;
	}

	@Override
	public void visit(MappingVisitor visitor) throws IOException {
		MemoryMappingTree calamus = intermediaryTree.get();
		int calamusId = calamus.getNamespaceId(INTERMEDIARY);

		if (calamusId == MappingTree.NULL_NAMESPACE_ID) {
			throw new IOException("Intermediary mappings have no " + INTERMEDIARY + " namespace");
		}

		String srg;
		Csv fields = new Csv();
		Csv methods = new Csv();
		Csv params = new Csv();

		try (ZipFile zip = new ZipFile(forgeSrc.toFile())) {
			srg = read(zip, "joined.srg");

			if (mcpNames) {
				fields.read(read(zip, "fields.csv"));
				methods.read(read(zip, "methods.csv"));
			}

			params.read(read(zip, "params.csv"));
		}

		MemoryMappingTree stubTree = new MemoryMappingTree();
		MappingReader.read(stubs, stubTree);

		MemoryMappingTree out = new MemoryMappingTree();
		out.visitHeader();
		out.visitNamespaces(INTERMEDIARY, List.of(OFFICIAL, NAMED));
		out.visitContent();

		// Class names first, so that stubs can override the SRG ones
		Map<String, String> classNames = new LinkedHashMap<>();
		Map<String, String> stubIntermediaries = new HashMap<>();
		List<String[]> fieldLines = new ArrayList<>();
		List<String[]> methodLines = new ArrayList<>();

		for (String line : srg.split("\r?\n")) {
			String[] parts = line.trim().split("\\s+");

			switch (parts[0]) {
			case "CL:" -> classNames.put(parts[1], relocate(parts[2]));
			case "FD:" -> fieldLines.add(parts);
			case "MD:" -> methodLines.add(parts);
			default -> {
			}
			}
		}

		int stubOfficialId = stubTree.getNamespaceId(OFFICIAL);
		int stubIntermediaryId = stubTree.getNamespaceId(INTERMEDIARY);
		int stubNamedId = stubTree.getNamespaceId(NAMED);

		for (MappingTree.ClassMapping stub : stubTree.getClasses()) {
			String official = stub.getName(stubOfficialId);
			classNames.put(official, stub.getName(stubNamedId));
			stubIntermediaries.put(official, stub.getName(stubIntermediaryId));
		}

		int missing = 0;

		for (Map.Entry<String, String> entry : classNames.entrySet()) {
			MappingTree.ClassMapping calamusClass = calamus.getClass(entry.getKey());
			String intermediary = calamusClass != null ? calamusClass.getDstName(calamusId) : stubIntermediaries.get(entry.getKey());

			if (intermediary == null) {
				missing++;
				continue;
			}

			out.visitClass(intermediary);
			out.visitDstName(MappedElementKind.CLASS, OFFICIAL_ID, entry.getKey());
			out.visitDstName(MappedElementKind.CLASS, NAMED_ID, entry.getValue());
		}

		for (String[] parts : fieldLines) {
			// FD: <official owner>/<official name> <srg owner>/<srg name>
			String[] official = splitMember(parts[1]);
			String srgName = splitMember(parts[2])[1];
			MappingTree.ClassMapping calamusClass = calamus.getClass(official[0]);
			MappingTree.FieldMapping field = calamusClass == null ? null : calamusClass.getField(official[1], null);

			if (field == null) {
				if (!official[1].equals(srgName)) missing++;
				continue;
			}

			out.visitClass(calamusClass.getDstName(calamusId));
			out.visitField(field.getDstName(calamusId), calamus.mapDesc(field.getSrcDesc(), calamusId));
			out.visitDstName(MappedElementKind.FIELD, OFFICIAL_ID, official[1]);
			out.visitDstName(MappedElementKind.FIELD, NAMED_ID, fields.name(srgName));
			comment(out, MappedElementKind.FIELD, fields.doc(srgName));
		}

		// SRG method id (the number in func_<id>_<suffix>) -> intermediary methods, to find the methods of parameters
		Map<String, List<String[]>> methodsById = new HashMap<>();
		Map<String, List<String>> supers = readHierarchy();

		for (String[] parts : methodLines) {
			// MD: <official owner>/<official name> <official desc> <srg owner>/<srg name> <srg desc>
			String[] official = splitMember(parts[1]);
			String srgName = splitMember(parts[3])[1];
			MappingTree.ClassMapping calamusClass = calamus.getClass(official[0]);
			// Calamus only maps methods where they are first declared, while SRG lists overrides too
			MappingTree.MethodMapping method = calamusClass == null ? null : findMethod(calamus, supers, official[0], official[1], parts[2], new HashSet<>());

			if (method == null) {
				// Unobfuscated methods (enum values(), toString()...) keep their name either way
				if (!official[1].equals(srgName)) missing++;
				continue;
			}

			String[] intermediary = {calamusClass.getDstName(calamusId), method.getDstName(calamusId), calamus.mapDesc(parts[2], calamusId)};
			out.visitClass(intermediary[0]);
			out.visitMethod(intermediary[1], intermediary[2]);
			out.visitDstName(MappedElementKind.METHOD, OFFICIAL_ID, official[1]);
			out.visitDstName(MappedElementKind.METHOD, NAMED_ID, methods.name(srgName));
			comment(out, MappedElementKind.METHOD, methods.doc(srgName));

			String[] srgParts = srgName.split("_");

			if (srgParts.length > 2 && srgParts[0].equals("func")) {
				methodsById.computeIfAbsent(srgParts[1], id -> new ArrayList<>()).add(intermediary);
			}
		}

		for (Map.Entry<String, String> param : params.names.entrySet()) {
			// p_<method id>_<lv index>_, constructors (p_i<id>_<index>_) cannot be matched to their method
			Matcher matcher = PARAM.matcher(param.getKey());

			if (!matcher.matches()) continue;

			int lvIndex = Integer.parseInt(matcher.group(2));
			String name = mcpNames ? param.getValue() : param.getKey();

			for (String[] method : methodsById.getOrDefault(matcher.group(1), List.of())) {
				out.visitClass(method[0]);
				out.visitMethod(method[1], method[2]);
				out.visitMethodArg(-1, lvIndex, null);
				out.visitDstName(MappedElementKind.METHOD_ARG, NAMED_ID, name);
			}
		}

		out.visitEnd();

		if (missing > 0) {
			logger.warn("{} SRG entries of {} have no Calamus intermediary and were skipped", missing, forgeSrc.getFileName());
		}

		out.accept(visitor);
	}

	private static MappingTree.MethodMapping findMethod(MappingTree calamus, Map<String, List<String>> supers, String owner,
			String name, String desc, Set<String> visited) {
		if (!visited.add(owner)) return null;

		MappingTree.ClassMapping mapping = calamus.getClass(owner);
		MappingTree.MethodMapping method = mapping == null ? null : mapping.getMethod(name, desc);

		if (method != null) return method;

		for (String parent : supers.getOrDefault(owner, List.of())) {
			method = findMethod(calamus, supers, parent, name, desc, visited);
			if (method != null) return method;
		}

		return null;
	}

	/**
	 * Official class name -> its super class and interfaces, for the classes of the Minecraft jars.
	 */
	private Map<String, List<String>> readHierarchy() throws IOException {
		Map<String, List<String>> supers = new HashMap<>();

		for (Path jar : minecraftJars) {
			try (ZipFile zip = new ZipFile(jar.toFile())) {
				for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements(); ) {
					ZipEntry entry = entries.nextElement();
					if (!entry.getName().endsWith(".class")) continue;

					try (InputStream in = zip.getInputStream(entry)) {
						ClassReader reader = new ClassReader(in);
						List<String> parents = new ArrayList<>();
						if (reader.getSuperName() != null) parents.add(reader.getSuperName());
						parents.addAll(List.of(reader.getInterfaces()));
						supers.putIfAbsent(reader.getClassName(), parents);
					}
				}
			}
		}

		return supers;
	}

	private static void comment(MemoryMappingTree tree, MappedElementKind kind, String comment) {
		if (comment != null && !comment.isEmpty()) {
			tree.visitComment(kind, comment);
		}
	}

	/**
	 * Minecraft ships an obfuscated copy of argo, which SRG maps back to {@code argo/}: it is moved under
	 * {@code relocated/} so that it does not clash with the real argo library FML depends on.
	 */
	private static String relocate(String srgClass) {
		return srgClass.startsWith(ARGO_PACKAGE) ? RELOCATED_PREFIX + srgClass : srgClass;
	}

	private static String[] splitMember(String member) {
		int separator = member.lastIndexOf('/');
		return new String[] {member.substring(0, separator), member.substring(separator + 1)};
	}

	private static String read(ZipFile zip, String name) throws IOException {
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
	 * An MCP CSV: {@code searge,name,side[,desc]}. Members it does not name keep their SRG name.
	 */
	private static final class Csv {
		private final Map<String, String> names = new LinkedHashMap<>();
		private final Map<String, String> docs = new HashMap<>();

		void read(String text) {
			String[] lines = text.split("\r?\n");

			for (int i = 1; i < lines.length; i++) {
				String[] columns = lines[i].split(",", 4);
				if (columns.length < 2 || columns[0].isEmpty() || columns[1].isEmpty()) continue;

				names.put(columns[0], columns[1]);

				if (columns.length == 4 && !columns[3].isEmpty()) {
					String doc = columns[3];

					if (doc.length() >= 2 && doc.startsWith("\"") && doc.endsWith("\"")) {
						doc = doc.substring(1, doc.length() - 1).replace("\"\"", "\"");
					}

					docs.put(columns[0], doc);
				}
			}
		}

		String name(String srg) {
			return names.getOrDefault(srg, srg);
		}

		String doc(String srg) {
			return docs.get(srg);
		}
	}
}
