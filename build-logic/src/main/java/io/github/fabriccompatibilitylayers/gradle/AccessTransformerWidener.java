package io.github.fabriccompatibilitylayers.gradle;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.gradle.api.Project;
import org.gradle.api.logging.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import net.fabricmc.classtweaker.api.ClassTweaker;
import net.fabricmc.classtweaker.api.ClassTweakerReader;
import net.fabricmc.classtweaker.api.ClassTweakerWriter;
import net.fabricmc.classtweaker.api.visitor.AccessWidenerVisitor;
import net.fabricmc.classtweaker.api.visitor.AccessWidenerVisitor.AccessType;
import net.fabricmc.classtweaker.api.visitor.ClassTweakerVisitor;
import net.fabricmc.classtweaker.visitors.ClassTweakerRemapperVisitor;
import net.fabricmc.loom.LoomGradleExtension;
import net.fabricmc.loom.api.mappings.layered.MappingsNamespace;
import net.fabricmc.loom.util.Constants;
import net.fabricmc.loom.util.TinyRemapperHelper;
import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.tree.MemoryMappingTree;
import net.fabricmc.tinyremapper.TinyRemapper;

/**
 * Builds a project's access widener from its legacy access transformer.
 *
 * <ol>
 *     <li>the access transformer, in the official namespace, is converted to an access widener in that same
 *     namespace ({@code converted_at.accesswidener})</li>
 *     <li>that access widener is remapped to named</li>
 *     <li>it is merged with the hand written, named entries of {@code fabric-specific.classtweaker}, if there is one,
 *     into the access widener Loom and the mod use</li>
 * </ol>
 *
 * <p>The conversion follows FML's {@code AccessTransformer}: {@code public}, {@code protected} and {@code default}
 * become {@code accessible} (an access widener can only make a member public), {@code private} is dropped (an access
 * widener cannot narrow), {@code -f} on a final field or class becomes {@code mutable} or {@code extendable} (FML
 * ignores it on methods), {@code +f} is dropped (an access widener cannot add final). {@code *} and {@code *()}
 * expand to every field and every method, constructors included, of the class.
 *
 * <p>It needs the mappings and the Minecraft jars, so it runs in Loom's afterEvaluate, from the access widener
 * property, which Loom reads after setting those up.
 */
final class AccessTransformerWidener {
	private static final String CONVERTED_FILE = "converted_at.accesswidener";
	private static final String FABRIC_SPECIFIC_FILE = "fabric-specific.classtweaker";
	// Bump when the same inputs start producing a different access widener
	private static final int VERSION = 1;

	private final Project project;
	private final File accessTransformer;
	private final File output;
	private boolean generated;

	AccessTransformerWidener(Project project, File accessTransformer, File output) {
		this.project = project;
		this.accessTransformer = accessTransformer;
		this.output = output;
	}

	/**
	 * Generates the access widener the first time it is called, then returns it.
	 */
	synchronized File get() {
		if (!generated) {
			try {
				generate();
			} catch (IOException e) {
				throw new UncheckedIOException("Could not convert the access transformer of " + project.getPath(), e);
			}

			generated = true;
		}

		return output;
	}

	private void generate() throws IOException {
		LoomGradleExtension loom = LoomGradleExtension.get(project);
		if (loom.getMappingConfigurationOrNull() == null) {
			throw new IllegalStateException("The access widener of " + project.getPath()
					+ " was read before Loom set up the mappings it is generated with");
		}

		Path mappings = loom.getMappingConfiguration().tinyMappings;
		Path converted = project.file(CONVERTED_FILE).toPath();
		Path fabricSpecific = project.file(FABRIC_SPECIFIC_FILE).toPath();
		Path out = output.toPath();
		Path stamp = project.getLayout().getProjectDirectory().getAsFile().toPath().resolve(".gradle/flf/access-widener.stamp");

		String inputsKey = hash(accessTransformer.toPath(), fabricSpecific, mappings);

		if (Files.exists(stamp) && Files.readString(stamp).equals(inputsKey + "\n" + hash(converted, out))) return;

		project.getLogger().lifecycle(":converting {} to an access widener", project.relativePath(accessTransformer));

		List<Path> minecraftJars = loom.getMinecraftJars(MappingsNamespace.OFFICIAL);
		byte[] convertedContent = convert(Files.readAllLines(accessTransformer.toPath()), readMembers(minecraftJars), project.getLogger());
		Files.write(converted, convertedContent);

		int version = ClassTweakerReader.readVersion(convertedContent);
		byte[] fabricSpecificContent = null;

		if (Files.exists(fabricSpecific)) {
			fabricSpecificContent = Files.readAllBytes(fabricSpecific);
			version = Math.max(version, ClassTweakerReader.readVersion(fabricSpecificContent));
		}

		ClassTweakerWriter writer = ClassTweakerWriter.create(version);
		ClassTweakerVisitor merged = new DeduplicatingVisitor(writer);
		remapToNamed(convertedContent, merged, mappings, minecraftJars);

		if (fabricSpecificContent != null) {
			ClassTweakerReader.create(merged).read(fabricSpecificContent, MappingsNamespace.NAMED.toString());
		}

		Files.createDirectories(out.getParent());
		Files.write(out, writer.getOutput());

		Files.createDirectories(stamp.getParent());
		Files.writeString(stamp, inputsKey + "\n" + hash(converted, out));
	}

	private void remapToNamed(byte[] content, ClassTweakerVisitor target, Path mappings, List<Path> minecraftJars) throws IOException {
		MemoryMappingTree tree = new MemoryMappingTree();
		MappingReader.read(mappings, tree);

		TinyRemapper remapper = TinyRemapper.newRemapper()
				.withMappings(TinyRemapperHelper.create(tree, MappingsNamespace.OFFICIAL.toString(), MappingsNamespace.NAMED.toString(), true))
				.build();

		try {
			List<Path> classpath = new ArrayList<>(minecraftJars);
			project.getConfigurations().getByName(Constants.Configurations.MINECRAFT_COMPILE_LIBRARIES).getFiles()
					.forEach(file -> classpath.add(file.toPath()));
			remapper.readClassPath(classpath.toArray(Path[]::new));

			ClassTweakerReader.create(new ClassTweakerRemapperVisitor(target, remapper.getEnvironment().getRemapper(),
					MappingsNamespace.OFFICIAL.toString(), MappingsNamespace.NAMED.toString())).read(content);
		} finally {
			remapper.finish();
		}
	}

	static byte[] convert(List<String> lines, Map<String, ClassMembers> classes, Logger logger) {
		ClassTweakerWriter writer = ClassTweakerWriter.create(ClassTweaker.AW_V2);
		ClassTweakerVisitor visitor = new DeduplicatingVisitor(writer);
		visitor.visitHeader(MappingsNamespace.OFFICIAL.toString());

		for (String rawLine : lines) {
			int comment = rawLine.indexOf('#');
			String line = (comment < 0 ? rawLine : rawLine.substring(0, comment)).trim();
			if (line.isEmpty()) continue;

			String[] parts = line.split("\\s+");

			if (parts.length != 2) {
				throw new IllegalArgumentException("Invalid access transformer line: " + rawLine);
			}

			String modifier = parts[0];
			boolean removeFinal = modifier.endsWith("-f");
			if (removeFinal || modifier.endsWith("+f")) modifier = modifier.substring(0, modifier.length() - 2);

			boolean widen = switch (modifier) {
			case "public", "protected", "default" -> true;
			case "private" -> false;
			default -> throw new IllegalArgumentException("Unknown access " + parts[0] + " in access transformer line: " + rawLine);
			};

			String target = parts[1];
			int dot = target.indexOf('.');
			// As in FML, the class is the part before the first dot: the targeted classes are all in the root package
			String owner = dot < 0 ? target : target.substring(0, dot);
			ClassMembers members = classes.get(owner);

			if (members == null) {
				logger.warn("Access transformer targets unknown class {}: {}", owner, rawLine);
				continue;
			}

			AccessWidenerVisitor access = visitor.visitAccessWidener(owner);

			if (dot < 0) {
				if (widen) access.visitClass(AccessType.ACCESSIBLE, false);
				if (removeFinal && (members.access & Opcodes.ACC_FINAL) != 0) access.visitClass(AccessType.EXTENDABLE, false);
				continue;
			}

			String member = target.substring(dot + 1);
			int paren = member.indexOf('(');

			if (paren < 0) {
				boolean any = false;

				for (Member field : members.fields) {
					if (!member.equals("*") && !member.equals(field.name)) continue;

					if (widen) access.visitField(field.name, field.desc, AccessType.ACCESSIBLE, false);
					if (removeFinal && (field.access & Opcodes.ACC_FINAL) != 0) access.visitField(field.name, field.desc, AccessType.MUTABLE, false);
					any = true;
				}

				if (!any) logger.warn("Access transformer targets unknown field: {}", rawLine);
			} else {
				String name = member.substring(0, paren);
				String desc = member.substring(paren);
				boolean any = false;

				for (Member method : members.methods) {
					if (method.name.equals("<clinit>")) continue;
					if (!name.equals("*") && !(name.equals(method.name) && desc.equals(method.desc))) continue;

					if (widen) access.visitMethod(method.name, method.desc, AccessType.ACCESSIBLE, false);
					any = true;
				}

				if (!any) logger.warn("Access transformer targets unknown method: {}", rawLine);
			}
		}

		return writer.getOutput();
	}

	private static Map<String, ClassMembers> readMembers(List<Path> jars) throws IOException {
		Map<String, ClassMembers> classes = new HashMap<>();

		for (Path jar : jars) {
			try (ZipFile zip = new ZipFile(jar.toFile())) {
				for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements(); ) {
					ZipEntry entry = entries.nextElement();
					if (!entry.getName().endsWith(".class")) continue;

					try (InputStream in = zip.getInputStream(entry)) {
						new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
							private ClassMembers members;

							@Override
							public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
								members = new ClassMembers(access);
								classes.putIfAbsent(name, members);
							}

							@Override
							public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
								members.fields.add(new Member(access, name, descriptor));
								return null;
							}

							@Override
							public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
								members.methods.add(new Member(access, name, descriptor));
								return null;
							}
						}, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
					}
				}
			}
		}

		return classes;
	}

	private static String hash(Path... files) throws IOException {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			digest.update((byte) VERSION);

			for (Path file : files) {
				digest.update(file.toString().getBytes(StandardCharsets.UTF_8));
				if (Files.exists(file)) digest.update(Files.readAllBytes(file));
				digest.update((byte) 0);
			}

			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	record Member(int access, String name, String desc) {
	}

	static final class ClassMembers {
		final int access;
		final List<Member> fields = new ArrayList<>();
		final List<Member> methods = new ArrayList<>();

		ClassMembers(int access) {
			this.access = access;
		}
	}

	/**
	 * Drops the entries already visited, which an access transformer repeats and a merge can produce.
	 */
	private static final class DeduplicatingVisitor implements ClassTweakerVisitor {
		private final ClassTweakerVisitor delegate;
		private final Set<String> seen = new HashSet<>();

		DeduplicatingVisitor(ClassTweakerVisitor delegate) {
			this.delegate = delegate;
		}

		@Override
		public void visitHeader(String namespace) {
			delegate.visitHeader(namespace);
		}

		@Override
		public AccessWidenerVisitor visitAccessWidener(String owner) {
			AccessWidenerVisitor access = delegate.visitAccessWidener(owner);
			if (access == null) return null;

			return new AccessWidenerVisitor() {
				@Override
				public void visitClass(AccessType type, boolean transitive) {
					if (seen.add(type + " " + transitive + " class " + owner)) access.visitClass(type, transitive);
				}

				@Override
				public void visitMethod(String name, String descriptor, AccessType type, boolean transitive) {
					if (seen.add(type + " " + transitive + " method " + owner + " " + name + descriptor)) {
						access.visitMethod(name, descriptor, type, transitive);
					}
				}

				@Override
				public void visitField(String name, String descriptor, AccessType type, boolean transitive) {
					if (seen.add(type + " " + transitive + " field " + owner + " " + name + " " + descriptor)) {
						access.visitField(name, descriptor, type, transitive);
					}
				}
			};
		}

		@Override
		public void visitInjectedInterface(String owner, String iface, boolean transitive) {
			if (seen.add("interface " + transitive + " " + owner + " " + iface)) delegate.visitInjectedInterface(owner, iface, transitive);
		}

		@Override
		public void visitEnumExtension(String owner, String addedConstant, boolean transitive) {
			if (seen.add("enum " + transitive + " " + owner + " " + addedConstant)) delegate.visitEnumExtension(owner, addedConstant, transitive);
		}
	}
}
