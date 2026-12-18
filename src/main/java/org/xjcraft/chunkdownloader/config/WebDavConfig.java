package org.xjcraft.chunkdownloader.config;

import lombok.Data;
import org.xjcraft.annotation.Instance;
import org.xjcraft.annotation.RConfig;

import java.util.HashMap;
import java.util.Map;

@Data
@RConfig(configName = "webdav.yml")
public class WebDavConfig {
    @Instance
    public static WebDavConfig config = new WebDavConfig();

    // 插件服务端访问的 WebDAV 地址，如 http://10.2.3.8:12469
    String baseUrl = "";
    String user = "";
    String password = "";
    // WebDAV 路径前缀；同时是公开下载口（12468）的根
    String root = "/backup/mc-debian";
    // 玩家下载链接前缀，对应 root
    String publicBaseUrl = "";
    String fname = "r.%x%.%y%.mca";
    // world 名 -> 相对 root 的目录（不带 %s），分享与回滚共用
    Map<String, String> worlds = new HashMap<String, String>() {{
        put("MainLand", "MainLand/dimensions/minecraft/overworld/region");
        put("MainLand_nether", "MainLand_nether/dimensions/minecraft/the_nether/region");
        put("MainLand_the_end", "MainLand_the_end/dimensions/minecraft/the_end/region");
    }};
}
