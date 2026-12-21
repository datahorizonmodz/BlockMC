// SPDX-License-Identifier: AGPL-3.0-or-later
// Host QA only. Compares every actual key/value without printing identifiers or player metadata.
import io.github.datahorizonmodz.blockmc.engine.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import kotlin.Unit;

public final class CompareSnapshot {
    public static void main(String[] a) throws Exception {
        if(a.length!=2 && a.length!=3) throw new IllegalArgumentException("WORLD_DIR NATIVE_DUMP_DIR [SURFACE_GOLDEN_PATH]");
        File world=new File(a[0]); Path dump=Path.of(a[1]); Set<String> seen=new HashSet<>();
        try(BedrockDb db=BedrockDb.Companion.open(new File(world,"db"),()->false)) {
            db.forEachKey(()->false, key->{
                var hex=HexFormat.of().formatHex(key);
                try{
                    if(!seen.add(hex)||!Arrays.equals(db.get(key),Files.readAllBytes(dump.resolve(hex))))
                        throw new IllegalStateException("Different logical record");
                }catch(IOException ex){throw new UncheckedIOException(ex);}
                return Unit.INSTANCE;
            });
        }
        try(var raw=Files.list(dump)){
            if(!seen.equals(new HashSet<>(raw.map(p->p.getFileName().toString()).toList())))
                throw new IllegalStateException("Different key set");
        }
        System.out.println("Kotlin/native equal: "+seen.size()+" keys and byte values");
        try(BedrockMap map=BedrockMap.Companion.open(world,()->false)){
            System.out.println("Indexed chunks: "+map.getChunks().size()+"; markers: "+map.getMarkers().size());
            if(a.length==3){
                List<String> expected=Files.readAllLines(Path.of(a[2]));
                int n=0;
                for(ChunkPos pos:map.getChunks()) if(pos.getDimension()==0){
                    var cells=map.tile(pos,MapMode.SURFACE,0).getCells();
                    for(int i=0;i<cells.size();i++){
                        var cell=cells.get(i);
                        if(cell.getBlock()==null) continue;
                        String row=pos.getX()+"\t"+pos.getZ()+"\t"+(i%16)+"\t"+(i/16)+"\t"+
                            cell.getBlock()+"\t"+cell.getY()+"\t"+cell.getBiome();
                        if(n>=expected.size() || !expected.get(n++).equals(row))
                            throw new IllegalStateException("Surface golden differs at row "+n);
                    }
                }
                if(n!=expected.size()) throw new IllegalStateException("Missing surface rows");
                System.out.println("Independent coordinate/top block/Y/biome agreement: "+n+" observed columns");
            }
            for(MapMode mode:MapMode.values()){
                long sampled=0,known=0;int y=mode==MapMode.BIOME?Integer.MIN_VALUE:0;
                for(ChunkPos pos:map.getChunks()){
                    for(MapCell c:map.tile(pos,mode,y).getCells()){
                        ++sampled;
                        if(mode==MapMode.BIOME?c.getBiome()!=null:mode==MapMode.HEIGHT?c.getY()!=null:c.getBlock()!=null)++known;
                    }
                }
                System.out.println(mode+": "+known+"/"+sampled+" located data cells (slice at Y0; biome at surface)");
            }
            System.out.println("Partial coverage notes: "+map.getNotes().size());
        }
    }
}
