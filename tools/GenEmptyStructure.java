import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Writes the tiny 1x1x1 "empty" structure the game tests run in.
 * Run from the project folder:  java tools/GenEmptyStructure.java
 */
public class GenEmptyStructure {
    public static void main(String[] args) throws Exception {
        File out = new File("src/main/resources/data/faceless/structure/empty.nbt");
        out.getParentFile().mkdirs();
        try (DataOutputStream d = new DataOutputStream(new GZIPOutputStream(new FileOutputStream(out)))) {
            d.writeByte(10); d.writeUTF("");                 // root compound
            d.writeByte(3); d.writeUTF("DataVersion"); d.writeInt(3955);
            d.writeByte(9); d.writeUTF("size"); d.writeByte(3); d.writeInt(3);
            d.writeInt(1); d.writeInt(1); d.writeInt(1);
            d.writeByte(9); d.writeUTF("palette"); d.writeByte(10); d.writeInt(1);
            d.writeByte(8); d.writeUTF("Name"); d.writeUTF("minecraft:air");
            d.writeByte(0);
            d.writeByte(9); d.writeUTF("blocks"); d.writeByte(10); d.writeInt(1);
            d.writeByte(9); d.writeUTF("pos"); d.writeByte(3); d.writeInt(3);
            d.writeInt(0); d.writeInt(0); d.writeInt(0);
            d.writeByte(3); d.writeUTF("state"); d.writeInt(0);
            d.writeByte(0);
            d.writeByte(9); d.writeUTF("entities"); d.writeByte(10); d.writeInt(0);
            d.writeByte(0);                                  // end root
        }
        System.out.println("Wrote " + out.getPath());
    }
}
