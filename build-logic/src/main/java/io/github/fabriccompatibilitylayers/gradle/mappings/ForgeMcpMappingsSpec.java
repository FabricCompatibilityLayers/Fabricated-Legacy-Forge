package io.github.fabriccompatibilitylayers.gradle.mappings;

import java.util.Objects;

import net.fabricmc.loom.api.mappings.layered.MappingContext;
import net.fabricmc.loom.api.mappings.layered.spec.FileSpec;
import net.fabricmc.loom.api.mappings.layered.spec.MappingsSpec;

/**
 * Mappings read from the MCP data bundled in a Forge source zip, on top of Calamus intermediary.
 *
 * @param forgeSrc the Forge source zip, holding {@code fml/conf/joined.srg}, {@code joined.exc} and the MCP CSVs
 * @param stubs    a Tiny v2 file ({@code official intermediary named}) of class mappings that override
 *                 or extend the SRG ones; its intermediary names only count for classes Calamus does not map
 * @param mcpNames whether {@code named} uses MCP names, falling back to SRG names for members MCP did not name,
 *                 instead of the raw SRG names
 */
public record ForgeMcpMappingsSpec(FileSpec forgeSrc, FileSpec stubs, boolean mcpNames) implements MappingsSpec<ForgeMcpMappingsLayer> {
	// Bump when the layer starts producing different mappings from the same inputs
	private static final int VERSION = 5;

	@Override
	public ForgeMcpMappingsLayer createLayer(MappingContext context) {
		return new ForgeMcpMappingsLayer(context.intermediaryTree(), context.minecraftProvider().getMinecraftJars(),
				forgeSrc.get(context), stubs.get(context), mcpNames, context.getLogger());
	}

	@Override
	public int hashCode() {
		return Objects.hash("flf-forge-mcp", VERSION, forgeSrc.hashCode(), stubs.hashCode(), mcpNames);
	}
}
