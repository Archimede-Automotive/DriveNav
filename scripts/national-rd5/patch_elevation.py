"""Minimal pinned map-creator patch: use sealed local HGT grid and count coverage."""
import pathlib,sys,shutil
root=pathlib.Path(sys.argv[1])
p=root/"brouter-map-creator/src/main/java/btools/mapcreator/PosUnifier.java"
s=p.read_text()
def replace(a,b):
    global s
    if s.count(a)!=1:raise ValueError("Pinned map creator source mismatch: "+a)
    s=s.replace(a,b)
replace("  private String srtmfallbackdir;","  private String srtmfallbackdir;\n  private NationalHgtElevation nationalTerrain;\n  private long terrainNodes, terrainKnown, terrainZero;")
replace("    this.srtmfallbackdir = srtmfallbackdir;","    this.srtmfallbackdir = srtmfallbackdir;\n    nationalTerrain = new NationalHgtElevation(srtmdir);")
replace("    resetElevationRaster();\n    outNodeFile", "    resetElevationRaster();\n    terrainNodes=terrainKnown=terrainZero=0;\n    outNodeFile")
replace("    ElevationRaster srtm = srtmForNode(n.ilon, n.ilat);\n\n    if (srtm != null) n.selev = srtm.getElevation(n.ilon, n.ilat);","    n.selev = nationalTerrain.at(n.ilon,n.ilat);\n    terrainNodes++;\n    if(n.selev!=Short.MIN_VALUE){terrainKnown++;if(n.selev==0)terrainZero++;}")
replace("    nodesOutStream.close();\n    if (outNodeFile != null)","    nodesOutStream.close();\n    System.out.println(\"ELEVATION_NODE_COVERAGE \"+nodeFile.getName()+\" total=\"+terrainNodes+\" known=\"+terrainKnown+\" zero=\"+terrainZero);\n    if (outNodeFile != null)")
p.write_text(s)
shutil.copyfile(pathlib.Path(__file__).with_name("NationalHgtElevation.java"),p.with_name("NationalHgtElevation.java"))

# Pinned upstream dual iterator can select/delete the same intermediate tile.
# Research builds use a single synchronous iterator; exceptions propagate to main.
linker=root/"brouter-map-creator/src/main/java/btools/mapcreator/WayLinker.java"
s=linker.read_text()
a=s.index("    WayLinker master = new WayLinker();")
b=s.index("    s.join();",a)+len("    s.join();")
assert s[a:b].count("new Thread(")==2
s=s[:a]+"""    isSlave = false;
    tc = new ThreadController();
    _process(nodeTilesIn, wayTilesIn, borderFileIn, restrictionsFileIn, lookupFile, profileFile, dataTilesOut, dataTilesSuffix);
    new WayIterator(this, false, true).processDir(wayTilesIn, ".wt5");"""+s[b:]
needle="    if (nodeFile.exists()) {\n      reset();"
assert s.count(needle)==1
s=s.replace(needle,"    if (!nodeFile.isFile()) throw new java.io.FileNotFoundException(nodeFile.toString());\n"+needle)
linker.write_text(s)
