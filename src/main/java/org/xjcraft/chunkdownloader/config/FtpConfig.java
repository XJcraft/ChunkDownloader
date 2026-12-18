package org.xjcraft.chunkdownloader.config;

import lombok.Data;
import org.xjcraft.annotation.Instance;
import org.xjcraft.annotation.RConfig;

import java.util.HashMap;
import java.util.Map;

@Data
@RConfig(configName = "ftp.yml")
public class FtpConfig {
    @Instance
    public static FtpConfig config = new FtpConfig();

    // ---- FTP 分享 ----
    String ftpHost = "";
    int ftpPort = 21;
    String ftpUser = "";
    String ftpPassword = "";
    // Path prefix on the FTP server. Leave empty when directory layout mirrors OneDrive.
    String ftpRoot = "";
    boolean ftpPassive = true;

    // ---- FTPS 回滚 ----
    String ftpRollbackUser = "";
    String ftpRollbackPassword = "";
    // 回滚专用主机；留空回退到 ftpHost
    String ftpRollbackHost = "";
    int ftpRollbackPort = 0;
    // 回滚账号在 FTP 上的根目录
    String ftpRollbackRoot = "";
    // vsftpd 多用自签证书；仅在内网可信环境打开
    boolean ftpTrustAllCerts = false;

    // world 名 -> 该世界 region 文件在 FTP 上的目录（相对 ftpRollbackRoot）
    Map<String, String> rollbackWorlds = new HashMap<String, String>() {{
        put("MainLand", "MainLand/dimensions/minecraft/overworld/region");
        put("MainLand_nether", "MainLand_nether/dimensions/minecraft/the_nether/region");
        put("MainLand_the_end", "MainLand_the_end/dimensions/minecraft/the_end/region");
    }};
}
