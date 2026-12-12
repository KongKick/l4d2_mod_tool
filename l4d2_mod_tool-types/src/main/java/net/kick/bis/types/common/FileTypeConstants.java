package net.kick.bis.types.common;

public final class FileTypeConstants {

    /** 工具类禁止实例化 */
    private FileTypeConstants() {
    }

    public final static String VPK = "vpk";

    public final static String BAT = "bat";

    public final static String JPG = "jpg";

    public final static String JPEG = "jpeg";

    public final static String PNG = "png";

    public final static String GIF = "gif";

    public final static String META = "meta";

    public final static String ZIP = "zip";

    public final static String SEVEN_ZIP = "7z";

    public final static String MDL = "mdl";

    public final static String VMT = "vmt";

    public final static String VTF = "vtf";

    public final static String WAV = "wav";

    public final static String MP3 = "mp3";

    public final static String RES = "res";

    public final static String TXT = "txt";

    public final static String BSP = "bsp";

    public final static String TMP = "tmp";

    public final static String VVD = "vvd";

    public final static String VTX = "vtx";

    public final static String BMP = "bmp";

    public final static String PART = "part";

    public final static String NAV = "nav";

    public final static String PHY = "phy";

    public final static String VSCRIPT = "vscript";

    public final static String NUT = "nut";

    public final static String NUC = "nuc";

    public final static String DB = "db";

    public final static String TTF = "ttf";

    public final static String OTF = "otf";

    public final static String MDMP = "mdmp";

    public final static String DMP = "dmp";

    public final static String JSON = "json";

    public final static String CACHE = "cache";

    private final static String DX90 = "dx90";

    private final static String DX80 = "dx80";

    private final static String SW = "sw";

    public static String part() {
        return Constants.DOT + PART;
    }

    public static String dx90Vtx() {
        return Constants.DOT + DX90 + vtx();
    }

    public static String dx80Vtx() {
        return Constants.DOT + DX80 + vtx();
    }

    public static String swVtx() {
        return Constants.DOT + SW + vtx();
    }

    public static String vtx() {
        return Constants.DOT + VTX;
    }

    public static String vvd() {
        return Constants.DOT + VVD;
    }

    public static String tmp() {
        return Constants.DOT + TMP;
    }

    public static String bsp() {
        return Constants.DOT + BSP;
    }

    public static String mdl() {
        return Constants.DOT + MDL;
    }

    public static String res() {
        return Constants.DOT + RES;
    }

    public static String txt() {
        return Constants.DOT + TXT;
    }

    public static String vmt() {
        return Constants.DOT + VMT;
    }

    public static String vtf() {
        return Constants.DOT + VTF;
    }

    public static String wav() {
        return Constants.DOT + WAV;
    }

    public static String mp3() {
        return Constants.DOT + MP3;
    }

    public static String vpk() {return Constants.DOT + VPK;}

    public static String jpg() {
        return Constants.DOT + JPG;
    }

    public static String jpeg() {
        return Constants.DOT + JPEG;
    }

    public static String png() {
        return Constants.DOT + PNG;
    }

    public static String gif() {
        return Constants.DOT + GIF;
    }

    public static String meta() {
        return Constants.DOT + META;
    }

    public static String zip() {
        return Constants.DOT + ZIP;
    }

    public static String sevenZip() {
        return Constants.DOT + SEVEN_ZIP;
    }

    public static String bmp() {
        return Constants.DOT + BMP;
    }

    public static String nav() {
        return Constants.DOT + NAV;
    }

    public static String phy() {
        return Constants.DOT + PHY;
    }

    public static String vscript() {
        return Constants.DOT + VSCRIPT;
    }

    public static String nut() {
        return Constants.DOT + NUT;
    }

    public static String nuc() {
        return Constants.DOT + NUC;
    }

    public static String db() {
        return Constants.DOT + DB;
    }

    public static String ttf() {
        return Constants.DOT + TTF;
    }

    public static String otf() {
        return Constants.DOT + OTF;
    }

    public static String mdmp() {
        return Constants.DOT + MDMP;
    }

    public static String dmp() {
        return Constants.DOT + DMP;
    }

    public static String json() {
        return Constants.DOT + JSON;
    }

    public static String cache() {
        return Constants.DOT + CACHE;
    }

    public static String bat() {
        return Constants.DOT + BAT;
    }
}
