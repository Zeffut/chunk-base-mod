# Third-party notices

Chunk Base Mod includes the third-party code listed below. Each entry gives the project, its license, the files concerned and the full copyright notice.

## SeedcrackerX

- Project: https://github.com/19MisterX98/SeedcrackerX (master of 2026-10-12, commit `4f4067dd85d63ab99bf529f6aa04180a468a693c`)
- Authors: KaptainWutax, 19MisterX98 and contributors
- License: MIT
- Ported (adapted, not copied as is), each file keeping the notice below in its header:
  - `common/src/main/java/dev/zeffut/chunkbasemod/crack/Lifting.java`: the lifting path, the reduction of Structure Seeds and the Hashed Seed step of `cracker/storage/TimeMachine.java`, and the bit counts of `cracker/storage/DataStorage.java`.
  - `common/src/main/java/dev/zeffut/chunkbasemod/crack/TrialChambers.java`: the trial chambers placement of `structures/TrialChambers.java`.
  - `common/src/main/java/dev/zeffut/chunkbasemod/crack/Pillars.java`: the End pillars path, `cracker/PillarData.java` and the pillar seed search, the 2^32 Structure Seed search and `timeMachine` of `cracker/storage/TimeMachine.java`, and the base bits of `cracker/storage/DataStorage.java`.
  - `fabric/src/main/java/dev/zeffut/chunkbasemod/fabric/crack/`: the structure finders of `finder/structure/` and `finder/`:
    - `PieceFinder.java` (`PieceFinder.java`, `Finder.java`), `JigsawFinder.java`, `AbstractTempleFinder.java`;
    - `DesertPyramidFinder.java`, `JunglePyramidFinder.java`, `SwampHutFinder.java`, `IglooFinder.java`;
    - `BuriedTreasureFinder.java` (`BuriedTreasureFinder.java`, `BlockFinder.java`), `MonumentFinder.java`, `TrialChambersFinder.java`, `EndCityFinder.java`;
    - `EndPillarsFinder.java` (`finder/decorator/EndPillarsFinder.java`);
    - `ShipwreckFinder.java` (`ShipwreckFinder.java`, `BlockFinder.java`), whose chest analysis SeedcrackerX credits to casual-mod by skyrising (https://github.com/skyrising/casual-mod).

## SeedFinding libraries

Built from their sources at the commits SeedcrackerX uses and nested unmodified in the Fabric mod jar (Jar-in-Jar), each jar carrying its `LICENSE_<library>` file. See `seedfinding/`.

| Library | Project | Commit | Copyright |
|---|---|---|---|
| `mc_math` | https://github.com/SeedFinding/mc_math_java | `851e9d0577dfdca50154e98f1d334bd31c641326` | Copyright (c) 2020 KaptainWutax |
| `mc_seed` | https://github.com/SeedFinding/mc_seed_java | `55f6242001f7eb4226df4ed0d023f1838a54a99d` | Copyright (c) 2020 KaptainWutax, Neil |
| `mc_core` | https://github.com/SeedFinding/mc_core_java | `eee662999e9f3fe037476b6940dbd6d5e23cdbb6` | Copyright (c) 2020 KaptainWutax, Neil |
| `mc_feature` | https://github.com/SeedFinding/mc_feature_java | `755d3611ac1c499c28289ccca5b738af6a5859b7` | Copyright (c) 2020 KaptainWutax, Neil |

`mc_noise`, `mc_biome` and `mc_terrain` (same authors, MIT) are only compiled against to build `mc_feature`; they are not shipped.

## MIT License text

The notices above refer to this license, with each project's copyright line:

```
MIT License

Copyright (c) 2020 KaptainWutax

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
