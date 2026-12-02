/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), structures/TrialChambers.java, master of
 * 2026-10-12. Authors: KaptainWutax, 19MisterX98.
 *
 * MIT License
 *
 * Copyright (c) 2020 KaptainWutax
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package dev.zeffut.chunkbasemod.crack;

import com.seedfinding.mcbiome.biome.Biome;
import com.seedfinding.mccore.state.Dimension;
import com.seedfinding.mccore.version.MCVersion;
import com.seedfinding.mccore.version.VersionMap;
import com.seedfinding.mcfeature.structure.RegionStructure;
import com.seedfinding.mcfeature.structure.UniformStructure;

/**
 * Trial chambers, which the SeedFinding libraries predate: a linear spread of spacing 34, separation 12, salt
 * 94251327 (vanilla 26.3's structure_set, checked by the tests). Unchanged from SeedcrackerX but for the package;
 * only its placement is used, so its biome check (which SeedFinding cannot express) accepts every biome.
 */
final class TrialChambers extends UniformStructure<TrialChambers> {

    static final VersionMap<RegionStructure.Config> CONFIGS = new VersionMap<RegionStructure.Config>()
        .add(MCVersion.v1_21, new RegionStructure.Config(34, 12, 94251327));

    TrialChambers(MCVersion version) {
        super(CONFIGS.getAsOf(version), version);
    }

    public static String name() {
        return "trial_chambers";
    }

    @Override
    public Dimension getValidDimension() {
        return Dimension.OVERWORLD;
    }

    @Override
    public boolean isValidBiome(Biome biome) {
        return true;
    }
}
