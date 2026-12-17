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

    public final static String OBJ = "obj";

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

    private final static String BIN = "bin";

    public static String bin() {
        return StrConstants.DOT + BIN;
    }


    public static String part() {
        return StrConstants.DOT + PART;
    }

    public static String dx90Vtx() {
        return StrConstants.DOT + DX90 + vtx();
    }

    public static String dx80Vtx() {
        return StrConstants.DOT + DX80 + vtx();
    }

    public static String swVtx() {
        return StrConstants.DOT + SW + vtx();
    }

    public static String vtx() {
        return StrConstants.DOT + VTX;
    }

    public static String vvd() {
        return StrConstants.DOT + VVD;
    }

    public static String tmp() {
        return StrConstants.DOT + TMP;
    }

    public static String bsp() {
        return StrConstants.DOT + BSP;
    }

    public static String mdl() {
        return StrConstants.DOT + MDL;
    }

    public static String res() {
        return StrConstants.DOT + RES;
    }

    public static String txt() {
        return StrConstants.DOT + TXT;
    }

    public static String vmt() {
        return StrConstants.DOT + VMT;
    }

    public static String vtf() {
        return StrConstants.DOT + VTF;
    }

    public static String wav() {
        return StrConstants.DOT + WAV;
    }

    public static String mp3() {
        return StrConstants.DOT + MP3;
    }

    public static String vpk() {return StrConstants.DOT + VPK;}

    public static String jpg() {
        return StrConstants.DOT + JPG;
    }

    public static String jpeg() {
        return StrConstants.DOT + JPEG;
    }

    public static String png() {
        return StrConstants.DOT + PNG;
    }

    public static String gif() {
        return StrConstants.DOT + GIF;
    }

    public static String meta() {
        return StrConstants.DOT + META;
    }

    public static String zip() {
        return StrConstants.DOT + ZIP;
    }

    public static String sevenZip() {
        return StrConstants.DOT + SEVEN_ZIP;
    }

    public static String bmp() {
        return StrConstants.DOT + BMP;
    }

    public static String nav() {
        return StrConstants.DOT + NAV;
    }

    public static String phy() {
        return StrConstants.DOT + PHY;
    }

    public static String obj() {
        return StrConstants.DOT + OBJ;
    }

    public static String vscript() {
        return StrConstants.DOT + VSCRIPT;
    }

    public static String nut() {
        return StrConstants.DOT + NUT;
    }

    public static String nuc() {
        return StrConstants.DOT + NUC;
    }

    public static String db() {
        return StrConstants.DOT + DB;
    }

    public static String ttf() {
        return StrConstants.DOT + TTF;
    }

    public static String otf() {
        return StrConstants.DOT + OTF;
    }

    public static String mdmp() {
        return StrConstants.DOT + MDMP;
    }

    public static String dmp() {
        return StrConstants.DOT + DMP;
    }

    public static String json() {
        return StrConstants.DOT + JSON;
    }

    public static String cache() {
        return StrConstants.DOT + CACHE;
    }

    public static String bat() {
        return StrConstants.DOT + BAT;
    }
}
