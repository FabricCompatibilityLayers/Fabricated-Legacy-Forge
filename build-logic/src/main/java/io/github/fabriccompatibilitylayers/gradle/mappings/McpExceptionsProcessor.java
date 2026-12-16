package io.github.fabriccompatibilitylayers.gradle.mappings;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.zip.ZipFile;

import javax.inject.Inject;

import org.gradle.api.file.FileCollection;

import net.fabricmc.loom.api.mappings.layered.MappingsNamespace;
import net.fabricmc.loom.api.processor.MinecraftJarProcessor;
import net.fabricmc.loom.api.processor.ProcessorContext;
import net.fabricmc.loom.api.processor.SpecContext;
import net.fabricmc.mappingio.tree.MappingTree;

import net.ornithemc.exceptor.Exceptor;
import net.ornithemc.exceptor.io.ClassEntry;
import net.ornithemc.exceptor.io.ExceptionsFile;
import net.ornithemc.exceptor.io.MethodEntry;

/**
 * Adds the exceptions MCP lists in {@code joined.exc} to the Minecraft jar: the 1.3.2 jars declare none, and Ornithe
 * publishes no Raven exceptions for it.
 *
 * <p>The entries are moved from SRG to official names with {@code joined.srg}, then to named with the project's
 * mappings.
 */
public class McpExceptionsProcessor implements MinecraftJarProcessor<McpExceptionsProcessor.Spec> {
	// Bump when the processor starts producing a different jar from the same inputs
	private static final int VERSION = 2;

	private final FileCollection forgeSrc;
	private final String forgeSrcNotation;

	/**
	 * @param forgeSrc         the Forge source zip, holding {@code fml/conf/joined.srg} and {@code joined.exc}
	 * @param forgeSrcNotation its dependency notation, which identifies its content for caching
	 */
	@Inject
	public McpExceptionsProcessor(FileCollection forgeSrc, String forgeSrcNotation) {
		this.forgeSrc = forgeSrc;
		this.forgeSrcNotation = forgeSrcNotation;
	}

	@Override
	public String getName() {
		return "flf:mcp_exceptions";
	}

	@Override
	public Spec buildSpec(SpecContext context) {
		return new Spec(forgeSrcNotation);
	}

	@Override
	public void processJar(Path jar, Spec spec, ProcessorContext context) throws IOException {
		ExceptionsFile official = readOfficial(forgeSrc.getSingleFile().toPath());
		ExceptionsFile named = toNamed(official, context.getMappings());

		try {
			Exceptor.apply(jar, named);
		} catch (IOException e) {
			throw new IOException("Failed to add the MCP exceptions to " + jar, e);
		}
	}

	private static ExceptionsFile readOfficial(Path forgeSrc) throws IOException {
		String srg;
		String exc;

		try (ZipFile zip = new ZipFile(forgeSrc.toFile())) {
			srg = McpConf.read(zip, "joined.srg");
			exc = McpConf.read(zip, "joined.exc");
		}

		Map<String, String> classes = McpConf.srgToOfficialClasses(srg);
		// <srg owner>.<srg name><srg desc> -> official name and desc
		Map<String, String[]> methods = new HashMap<>();

		for (String line : srg.split("\r?\n")) {
			// MD: <official owner>/<official name> <official desc> <srg owner>/<srg name> <srg desc>
			String[] parts = line.trim().split("\\s+");
			if (!parts[0].equals("MD:")) continue;

			String srgMember = parts[3];
			int separator = srgMember.lastIndexOf('/');
			methods.put(srgMember.substring(0, separator) + "." + srgMember.substring(separator + 1) + parts[4],
					new String[] {parts[1].substring(parts[1].lastIndexOf('/') + 1), parts[2]});
		}

		ExceptionsFile excs = new ExceptionsFile(new TreeMap<>());

		for (McpConf.Exc entry : McpConf.readExc(exc)) {
			if (entry.exceptions().isEmpty()) continue;

			String owner = classes.get(entry.owner());
			// Not a Minecraft class
			if (owner == null) continue;

			// Methods SRG does not list (constructors, unobfuscated ones) keep their name
			String[] method = methods.getOrDefault(entry.owner() + "." + entry.name() + entry.desc(),
					new String[] {entry.name(), McpConf.mapDesc(entry.desc(), classes)});
			List<String> exceptions = new ArrayList<>(entry.exceptions().size());

			for (String exception : entry.exceptions()) {
				exceptions.add(classes.getOrDefault(exception, exception));
			}

			MethodEntry methodEntry = new MethodEntry(method[0], method[1], exceptions);
			excs.classes().computeIfAbsent(owner, name -> new ClassEntry(name, new TreeMap<>()))
					.methods().put(methodEntry.name() + methodEntry.descriptor(), methodEntry);
		}

		return excs;
	}

	/**
	 * Unlike Ploceus' {@code ExceptionsMapper}, keeps the name of the methods the mappings do not have (the overrides
	 * of library methods, such as {@code InputStream.read()}) instead of replacing it with their {@code owner.name desc}.
	 */
	private static ExceptionsFile toNamed(ExceptionsFile excs, MappingTree mappings) throws IOException {
		int officialId = mappings.getNamespaceId(MappingsNamespace.OFFICIAL.toString());
		int namedId = mappings.getNamespaceId(MappingsNamespace.NAMED.toString());

		if (officialId == MappingTree.NULL_NAMESPACE_ID || namedId == MappingTree.NULL_NAMESPACE_ID) {
			throw new IOException("Mappings have no official or named namespace");
		}

		ExceptionsFile named = new ExceptionsFile(new TreeMap<>());

		for (ClassEntry cls : excs.classes().values()) {
			ClassEntry namedCls = new ClassEntry(mappings.mapClassName(cls.name(), officialId, namedId), new TreeMap<>());
			named.classes().put(namedCls.name(), namedCls);

			for (MethodEntry method : cls.methods().values()) {
				MappingTree.MethodMapping mapping = mappings.getMethod(cls.name(), method.name(), method.descriptor(), officialId);
				String name = mapping == null || mapping.getName(namedId) == null ? method.name() : mapping.getName(namedId);
				List<String> exceptions = new ArrayList<>(method.exceptions().size());

				for (String exception : method.exceptions()) {
					exceptions.add(mappings.mapClassName(exception, officialId, namedId));
				}

				MethodEntry namedMethod = new MethodEntry(name, mappings.mapDesc(method.descriptor(), officialId, namedId), exceptions);
				namedCls.methods().put(namedMethod.name() + namedMethod.descriptor(), namedMethod);
			}
		}

		return named;
	}

	public record Spec(String forgeSrcNotation) implements MinecraftJarProcessor.Spec {
		@Override
		public int hashCode() {
			return Objects.hash("flf-mcp-exceptions", VERSION, forgeSrcNotation);
		}
	}
}
