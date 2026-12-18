# WebDAV 支持 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 给 ChunkDownloader 增加 `ShareMethod.WEBDAV`（公开下载链接 + 历史版本列表）和 WebDAV 回滚后端（默认，FTPS 保留），并把 FTP/FTPS 配置拆到 `ftp.yml`、WebDAV 配置放到 `webdav.yml`。

**Architecture:** 新增 `webdav` 包（`WebDavClient` + 纯函数 `DavListing` / `WebDavPaths`），用 JDK 21 内置 `java.net.http.HttpClient` 发 PROPFIND/GET，Basic 认证；回滚侧抽 `RemoteBackupClient` 接口，`FtpsClient` 与 `WebDavRollbackClient` 双实现，由 `rollbackBackend` 配置（默认 `WEBDAV`）选择。

**Tech Stack:** Java 21、Spigot API、JDK `java.net.http.HttpClient`、JDK DOM、JUnit 4、Maven（3.9.6，路径见下方命令）。

**设计文档：** `docs/superpowers/specs/2026-12-18-webdav-support-design.md`

**统一测试命令（bash，项目根目录 `D:\Onedrive\ProjectsPrivate\ChunkDownloader`）：**

```bash
MVN="/c/Users/Ree-z/.m2/wrapper/dists/apache-maven-3.9.6-bin/439sdfsg2nbdob9ciift5h5nse/apache-maven-3.9.6/bin/mvn"
"$MVN" -q -Dtest=TestClassName test
```

提交时统一用 `git commit -m "..." -m "ree.zhu@hairobotics.com"`。

---

## 文件结构

| 文件 | 动作 | 职责 |
|---|---|---|
| `pom.xml` | 修改 | `<java.version>` 1.8 → 21 |
| `src/main/java/org/xjcraft/chunkdownloader/config/FtpConfig.java` | 新增 | `ftp.yml`：FTP 分享 + FTPS 回滚配置 |
| `src/main/java/org/xjcraft/chunkdownloader/config/WebDavConfig.java` | 新增 | `webdav.yml`：WebDAV 连接、root、公开下载前缀、worlds |
| `src/main/java/org/xjcraft/chunkdownloader/config/AzureConfig.java` | 修改 | 加 `WEBDAV` 枚举值、`rollbackBackend`；移除 FTP/FTPS 字段 |
| `src/main/java/org/xjcraft/chunkdownloader/FtpUtil.java` | 修改 | 改读 `FtpConfig` |
| `src/main/java/org/xjcraft/chunkdownloader/rollback/RollbackBackend.java` | 新增 | 枚举 + `from(String)` |
| `src/main/java/org/xjcraft/chunkdownloader/rollback/RemoteBackupClient.java` | 新增 | 回滚远端客户端接口 |
| `src/main/java/org/xjcraft/chunkdownloader/rollback/FtpsClient.java` | 修改 | 实现接口、构造参数改 `FtpConfig` |
| `src/main/java/org/xjcraft/chunkdownloader/rollback/WebDavRollbackClient.java` | 新增 | `WebDavClient` 适配为 `RemoteBackupClient` |
| `src/main/java/org/xjcraft/chunkdownloader/rollback/RollbackService.java` | 修改 | 按后端选 client / 目录映射 / root |
| `src/main/java/org/xjcraft/chunkdownloader/webdav/DavEntry.java` | 新增 | PROPFIND 条目数据类 |
| `src/main/java/org/xjcraft/chunkdownloader/webdav/DavListing.java` | 新增 | PROPFIND XML 解析纯函数 |
| `src/main/java/org/xjcraft/chunkdownloader/webdav/WebDavPaths.java` | 新增 | 路径拼接 / 编码 / 公开链接纯函数 |
| `src/main/java/org/xjcraft/chunkdownloader/webdav/WebDavClient.java` | 新增 | PROPFIND / GET 客户端 |
| `src/main/java/org/xjcraft/chunkdownloader/CDCommand.java` | 修改 | `get()` 增加 `WEBDAV` 分享分支与 tellraw 辅助方法 |
| `src/test/java/...` | 新增/修改 | 对应单测（见各任务） |

---

### Task 1: 升级编译目标到 Java 21

**Files:**
- Modify: `pom.xml:14`

- [ ] **Step 1: 修改 pom.xml**

把：

```xml
        <java.version>1.8</java.version>
```

改为：

```xml
        <java.version>21</java.version>
```

- [ ] **Step 2: 跑现有测试确认升级不破坏构建**

Run: `MVN="/c/Users/Ree-z/.m2/wrapper/dists/apache-maven-3.9.6-bin/439sdfsg2nbdob9ciift5h5nse/apache-maven-3.9.6/bin/mvn"; "$MVN" test`
Expected: BUILD SUCCESS，现有全部测试通过

- [ ] **Step 3: Commit**

```bash
git add pom.xml
git commit -m "build: compile with Java 21" -m "ree.zhu@hairobotics.com"
```

---

### Task 2: 配置拆分（FtpConfig / WebDavConfig / AzureConfig / FtpUtil）

**Files:**
- Create: `src/main/java/org/xjcraft/chunkdownloader/config/FtpConfig.java`
- Create: `src/main/java/org/xjcraft/chunkdownloader/config/WebDavConfig.java`
- Modify: `src/main/java/org/xjcraft/chunkdownloader/config/AzureConfig.java`
- Modify: `src/main/java/org/xjcraft/chunkdownloader/FtpUtil.java`
- Modify: `src/test/java/org/xjcraft/chunkdownloader/FtpUtilTest.java`
- Test: `src/test/java/org/xjcraft/chunkdownloader/config/ConfigDefaultsTest.java`

- [ ] **Step 1: 写失败的测试**

创建 `src/test/java/org/xjcraft/chunkdownloader/config/ConfigDefaultsTest.java`：

```java
package org.xjcraft.chunkdownloader.config;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ConfigDefaultsTest {

    @Test
    public void webDavDefaults() {
        WebDavConfig cfg = new WebDavConfig();
        assertEquals("/backup/mc-debian", cfg.getRoot());
        assertEquals("r.%x%.%y%.mca", cfg.getFname());
        assertEquals("", cfg.getBaseUrl());
        assertEquals("", cfg.getPublicBaseUrl());
        assertEquals("MainLand/dimensions/minecraft/overworld/region",
                cfg.getWorlds().get("MainLand"));
        assertEquals("MainLand_nether/dimensions/minecraft/the_nether/region",
                cfg.getWorlds().get("MainLand_nether"));
        assertEquals("MainLand_the_end/dimensions/minecraft/the_end/region",
                cfg.getWorlds().get("MainLand_the_end"));
    }

    @Test
    public void ftpDefaults() {
        FtpConfig cfg = new FtpConfig();
        assertEquals(21, cfg.getFtpPort());
        assertTrue(cfg.isFtpPassive());
        assertFalse(cfg.isFtpTrustAllCerts());
        assertEquals("MainLand/dimensions/minecraft/overworld/region",
                cfg.getRollbackWorlds().get("MainLand"));
    }

    @Test
    public void azureConfigDefaults() {
        AzureConfig cfg = new AzureConfig();
        assertEquals(AzureConfig.ShareMethod.ONEDRIVE, cfg.getShareMethod());
        assertEquals("WEBDAV", cfg.getRollbackBackend());
        assertEquals(AzureConfig.ShareMethod.WEBDAV,
                AzureConfig.ShareMethod.valueOf("WEBDAV"));
    }
}
```

- [ ] **Step 2: 运行确认编译失败**

Run: `"$MVN" -q -Dtest=ConfigDefaultsTest test`
Expected: COMPILATION ERROR，提示找不到 `WebDavConfig` / `FtpConfig` / `getRollbackBackend`

- [ ] **Step 3: 创建 FtpConfig**

`src/main/java/org/xjcraft/chunkdownloader/config/FtpConfig.java`：

```java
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
```

- [ ] **Step 4: 创建 WebDavConfig**

`src/main/java/org/xjcraft/chunkdownloader/config/WebDavConfig.java`：

```java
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
```

- [ ] **Step 5: 修改 AzureConfig**

把 `src/main/java/org/xjcraft/chunkdownloader/config/AzureConfig.java` 改为（删除 FTP/FTPS 字段与 `rollbackWorlds`，新增 `rollbackBackend` 与 `WEBDAV` 枚举值）：

```java
package org.xjcraft.chunkdownloader.config;

import lombok.Data;
import org.xjcraft.annotation.Instance;
import org.xjcraft.annotation.RConfig;

import java.util.HashMap;
import java.util.Map;

@Data
@RConfig(configName = "azure.yml")
public class AzureConfig {
    public enum ShareMethod {ONEDRIVE, FTP, HTTP, WEBDAV}

    @Instance
    public static AzureConfig config = new AzureConfig();

    String clientId = "clientId";
    String clientSecret = "clientSecret";
    String tenantId = "tenantId";
    String userId = "userId";

    String fname = "r.%x%.%y%.mca";
    Map<String, String> worlds = new HashMap<String, String>() {{
        put("MainLand", "map/MainLand/region/%s");
        put("MainLand_nether", "MainLand_nether/DIM-1/region/%s");
        put("MainLand_the_end", "MainLand_the_end/DIM1/region/%s");
    }};

    ShareMethod shareMethod = ShareMethod.ONEDRIVE;

    // ---- OP hot rollback ----
    // WEBDAV（默认）| FTPS
    String rollbackBackend = "WEBDAV";
    int rollbackTokenTtlSeconds = 300;
    // teleport: 传送到同世界出生点; kick: 直接断开
    String rollbackKickMode = "teleport";
}
```

- [ ] **Step 6: 修改 FtpUtil 改读 FtpConfig**

`src/main/java/org/xjcraft/chunkdownloader/FtpUtil.java`：把 `import org.xjcraft.chunkdownloader.config.AzureConfig;` 改为 `import org.xjcraft.chunkdownloader.config.FtpConfig;`，把 `AzureConfig cfg = AzureConfig.config;` 改为 `FtpConfig cfg = FtpConfig.config;`（其余不变）。

- [ ] **Step 7: 修改 FtpUtilTest 改用 FtpConfig**

`src/test/java/org/xjcraft/chunkdownloader/FtpUtilTest.java`：把 `AzureConfig` 相关全部替换为 `FtpConfig`：

```java
package org.xjcraft.chunkdownloader;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.xjcraft.chunkdownloader.config.FtpConfig;

import static org.junit.Assert.assertEquals;

public class FtpUtilTest {

    private FtpConfig original;

    @Before
    public void setUp() {
        original = FtpConfig.config;
        FtpConfig cfg = new FtpConfig();
        cfg.setFtpHost("ftp.example.com");
        cfg.setFtpPort(21);
        cfg.setFtpUser("reader");
        cfg.setFtpPassword("pass123");
        cfg.setFtpRoot("");
        FtpConfig.config = cfg;
    }

    @After
    public void tearDown() {
        FtpConfig.config = original;
    }

    @Test
    public void basicPath() {
        assertEquals(
            "ftp://reader:pass123@ftp.example.com:21/map/MainLand/region/r.8.-6.mca",
            FtpUtil.buildUrl("map/MainLand/region/r.8.-6.mca")
        );
    }

    @Test
    public void leadingSlashInRelativePath() {
        assertEquals(
            "ftp://reader:pass123@ftp.example.com:21/map/MainLand/region/r.8.-6.mca",
            FtpUtil.buildUrl("/map/MainLand/region/r.8.-6.mca")
        );
    }

    @Test
    public void ftpRootNonEmpty() {
        FtpConfig.config.setFtpRoot("mapdata/");
        assertEquals(
            "ftp://reader:pass123@ftp.example.com:21/mapdata/map/MainLand/region/r.8.-6.mca",
            FtpUtil.buildUrl("map/MainLand/region/r.8.-6.mca")
        );
    }

    @Test
    public void specialCharsInPassword() {
        FtpConfig.config.setFtpPassword("p@ss:w/ord");
        assertEquals(
            "ftp://reader:p%40ss%3Aw%2Ford@ftp.example.com:21/map/r.1.1.mca",
            FtpUtil.buildUrl("map/r.1.1.mca")
        );
    }

    @Test
    public void nonDefaultPort() {
        FtpConfig.config.setFtpPort(2121);
        assertEquals(
            "ftp://reader:pass123@ftp.example.com:2121/map/r.1.1.mca",
            FtpUtil.buildUrl("map/r.1.1.mca")
        );
    }

    @Test
    public void spaceInPasswordBecomesPercent20() {
        FtpConfig.config.setFtpPassword("pa ss");
        assertEquals(
            "ftp://reader:pa%20ss@ftp.example.com:21/map/r.1.1.mca",
            FtpUtil.buildUrl("map/r.1.1.mca")
        );
    }
}
```

- [ ] **Step 8: 同步修改 FtpsClient 与 RollbackService 的配置引用（保持编译通过）**

- `FtpsClient.java`：`import org.xjcraft.chunkdownloader.config.AzureConfig;` → `import org.xjcraft.chunkdownloader.config.FtpConfig;`；构造器 `public FtpsClient(AzureConfig cfg)` → `public FtpsClient(FtpConfig cfg)`（方法体不变）。
- `RollbackService.java`（本步只做配置来源替换，后端选择在 Task 8 完成）：
  - 新增 `import org.xjcraft.chunkdownloader.config.FtpConfig;`
  - `remoteRegionDir(String worldName)` 中 `AzureConfig.config.getRollbackWorlds()` → `FtpConfig.config.getRollbackWorlds()`
  - `listVersions` 中 `new FtpsClient(AzureConfig.config)` → `new FtpsClient(FtpConfig.config)`；
    `RollbackPaths.historyDir(AzureConfig.config.getFtpRollbackRoot(), dir)` → `RollbackPaths.historyDir(FtpConfig.config.getFtpRollbackRoot(), dir)`
  - `download` 中 `new FtpsClient(AzureConfig.config)` → `new FtpsClient(FtpConfig.config)`；
    `final String root = AzureConfig.config.getFtpRollbackRoot();` → `final String root = FtpConfig.config.getFtpRollbackRoot();`

- [ ] **Step 9: 运行测试**

Run: `"$MVN" -q -Dtest=ConfigDefaultsTest,FtpUtilTest test`
Expected: 全部 PASS

- [ ] **Step 10: Commit**

```bash
git add src/main/java/org/xjcraft/chunkdownloader/config src/main/java/org/xjcraft/chunkdownloader/FtpUtil.java src/test/java/org/xjcraft/chunkdownloader/config/ConfigDefaultsTest.java src/test/java/org/xjcraft/chunkdownloader/FtpUtilTest.java src/main/java/org/xjcraft/chunkdownloader/rollback/FtpsClient.java src/main/java/org/xjcraft/chunkdownloader/rollback/RollbackService.java
git commit -m "feat: split FTP/WebDAV config into ftp.yml and webdav.yml" -m "ree.zhu@hairobotics.com"
```

---

### Task 3: RollbackBackend 枚举

**Files:**
- Create: `src/main/java/org/xjcraft/chunkdownloader/rollback/RollbackBackend.java`
- Test: `src/test/java/org/xjcraft/chunkdownloader/rollback/RollbackBackendTest.java`

- [ ] **Step 1: 写失败的测试**

`src/test/java/org/xjcraft/chunkdownloader/rollback/RollbackBackendTest.java`：

```java
package org.xjcraft.chunkdownloader.rollback;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class RollbackBackendTest {

    @Test
    public void nullOrEmptyDefaultsToWebDav() {
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from(null));
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from(""));
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from("   "));
    }

    @Test
    public void ftpsIsCaseInsensitive() {
        assertEquals(RollbackBackend.FTPS, RollbackBackend.from("FTPS"));
        assertEquals(RollbackBackend.FTPS, RollbackBackend.from("ftps"));
        assertEquals(RollbackBackend.FTPS, RollbackBackend.from(" Ftps "));
    }

    @Test
    public void webdavAndUnknownMapToWebDav() {
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from("WEBDAV"));
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from("webdav"));
        assertEquals(RollbackBackend.WEBDAV, RollbackBackend.from("s3"));
    }
}
```

- [ ] **Step 2: 运行确认编译失败**

Run: `"$MVN" -q -Dtest=RollbackBackendTest test`
Expected: COMPILATION ERROR，找不到 `RollbackBackend`

- [ ] **Step 3: 实现**

`src/main/java/org/xjcraft/chunkdownloader/rollback/RollbackBackend.java`：

```java
package org.xjcraft.chunkdownloader.rollback;

public enum RollbackBackend {
    WEBDAV, FTPS;

    public static RollbackBackend from(String value) {
        if (value != null && "FTPS".equalsIgnoreCase(value.trim())) {
            return FTPS;
        }
        return WEBDAV;
    }
}
```

- [ ] **Step 4: 运行测试**

Run: `"$MVN" -q -Dtest=RollbackBackendTest test`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add src/main/java/org/xjcraft/chunkdownloader/rollback/RollbackBackend.java src/test/java/org/xjcraft/chunkdownloader/rollback/RollbackBackendTest.java
git commit -m "feat: add RollbackBackend enum (WEBDAV default, FTPS optional)" -m "ree.zhu@hairobotics.com"
```

---

### Task 4: DavEntry 与 DavListing（PROPFIND XML 解析）

**Files:**
- Create: `src/main/java/org/xjcraft/chunkdownloader/webdav/DavEntry.java`
- Create: `src/main/java/org/xjcraft/chunkdownloader/webdav/DavListing.java`
- Test: `src/test/java/org/xjcraft/chunkdownloader/webdav/DavListingTest.java`

- [ ] **Step 1: 写失败的测试**

`src/test/java/org/xjcraft/chunkdownloader/webdav/DavListingTest.java`：

```java
package org.xjcraft.chunkdownloader.webdav;

import org.junit.Test;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class DavListingTest {

    private static final String SAMPLE =
            "<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n"
            + "<D:multistatus xmlns:D=\"DAV:\">\n"
            + "<D:response>\n"
            + "<D:href>/backup/.probe/</D:href>\n"
            + "<D:propstat><D:prop>\n"
            + "<D:displayname>.probe</D:displayname>\n"
            + "<D:getlastmodified>Thu, 17 Dec 2026 16:08:07 GMT</D:getlastmodified>\n"
            + "<D:resourcetype><D:collection/></D:resourcetype>\n"
            + "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>\n"
            + "</D:response>\n"
            + "<D:response>\n"
            + "<D:href>/backup/.probe/r.0.0.mca.20261019-0400</D:href>\n"
            + "<D:propstat><D:prop>\n"
            + "<D:displayname>r.0.0.mca.20261019-0400</D:displayname>\n"
            + "<D:getcontentlength>1</D:getcontentlength>\n"
            + "<D:getlastmodified>Thu, 17 Dec 2026 16:08:07 GMT</D:getlastmodified>\n"
            + "<D:resourcetype/>\n"
            + "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>\n"
            + "</D:response>\n"
            + "<D:response>\n"
            + "<D:href>/backup/.probe/with%20space.txt</D:href>\n"
            + "<D:propstat><D:prop><D:resourcetype/></D:prop>\n"
            + "<D:status>HTTP/1.1 200 OK</D:status></D:propstat>\n"
            + "</D:response>\n"
            + "</D:multistatus>";

    @Test
    public void parsesCollectionAndFiles() throws IOException {
        List<DavEntry> entries = DavListing.parsePropfind(SAMPLE);
        assertEquals(3, entries.size());

        DavEntry dir = entries.get(0);
        assertTrue(dir.isCollection());
        assertEquals(".probe", dir.getName());
        assertEquals(Long.valueOf(Instant.parse("2026-12-17T16:08:07Z").toEpochMilli()),
                dir.getModify());

        DavEntry file = entries.get(1);
        assertFalse(file.isCollection());
        assertEquals("r.0.0.mca.20261019-0400", file.getName());
        assertEquals(1L, file.getSize());
        assertEquals("/backup/.probe/r.0.0.mca.20261019-0400", file.getHref());
    }

    @Test
    public void decodesPercentEncodedHrefAndToleratesMissingProps() throws IOException {
        List<DavEntry> entries = DavListing.parsePropfind(SAMPLE);
        DavEntry spaced = entries.get(2);
        assertEquals("with space.txt", spaced.getName());
        assertEquals(0L, spaced.getSize());
        assertNull(spaced.getModify());
    }

    @Test(expected = IOException.class)
    public void malformedXmlThrows() throws IOException {
        DavListing.parsePropfind("<not-xml");
    }
}
```

- [ ] **Step 2: 运行确认编译失败**

Run: `"$MVN" -q -Dtest=DavListingTest test`
Expected: COMPILATION ERROR，找不到 `DavEntry` / `DavListing`

- [ ] **Step 3: 实现 DavEntry**

`src/main/java/org/xjcraft/chunkdownloader/webdav/DavEntry.java`：

```java
package org.xjcraft.chunkdownloader.webdav;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class DavEntry {
    /** 原始 href（含路径，可能百分号编码）。 */
    private String href;
    /** href 末段解码后的名字。 */
    private String name;
    private boolean collection;
    private long size;
    /** 远端修改时间（毫秒）；缺失或无法解析时为 null。 */
    private Long modify;
}
```

- [ ] **Step 4: 实现 DavListing**

`src/main/java/org/xjcraft/chunkdownloader/webdav/DavListing.java`：

```java
package org.xjcraft.chunkdownloader.webdav;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * PROPFIND 响应解析。纯函数，便于单测。
 */
public final class DavListing {

    private DavListing() {
    }

    public static List<DavEntry> parsePropfind(String xml) throws IOException {
        Document doc;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            try {
                factory.setFeature(
                        "http://apache.org/xml/features/disallow-doctype-decl", true);
            } catch (Exception ignored) {
            }
            DocumentBuilder builder = factory.newDocumentBuilder();
            doc = builder.parse(new InputSource(new StringReader(xml)));
        } catch (Exception e) {
            throw new IOException("WebDAV PROPFIND 响应解析失败: " + e.getMessage(), e);
        }
        NodeList responses = doc.getElementsByTagNameNS("DAV:", "response");
        List<DavEntry> result = new ArrayList<DavEntry>();
        for (int i = 0; i < responses.getLength(); i++) {
            Element response = (Element) responses.item(i);
            String href = textOf(response, "href");
            if (href == null) {
                continue;
            }
            String decoded = decodePath(href);
            boolean collection = response
                    .getElementsByTagNameNS("DAV:", "collection").getLength() > 0;
            long size = parseLong(textOf(response, "getcontentlength"));
            Long modify = parseDate(textOf(response, "getlastmodified"));
            result.add(new DavEntry(href, nameOf(decoded), collection, size, modify));
        }
        return result;
    }

    private static String textOf(Element parent, String localName) {
        NodeList nodes = parent.getElementsByTagNameNS("DAV:", localName);
        if (nodes.getLength() == 0) {
            return null;
        }
        Node node = nodes.item(0);
        String text = node.getTextContent();
        return text == null ? null : text.trim();
    }

    private static String decodePath(String href) {
        try {
            String path = new URI(href).getPath();
            return path == null ? href : path;
        } catch (URISyntaxException e) {
            return href;
        }
    }

    private static String nameOf(String decodedPath) {
        String p = decodedPath;
        while (p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        int slash = p.lastIndexOf('/');
        return slash < 0 ? p : p.substring(slash + 1);
    }

    private static long parseLong(String s) {
        if (s == null || s.isEmpty()) {
            return 0;
        }
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Long parseDate(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        try {
            return ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant().toEpochMilli();
        } catch (Exception e) {
            return null;
        }
    }
}
```

- [ ] **Step 5: 运行测试**

Run: `"$MVN" -q -Dtest=DavListingTest test`
Expected: PASS

- [ ] **Step 6: Commit**

```bash
git add src/main/java/org/xjcraft/chunkdownloader/webdav/DavEntry.java src/main/java/org/xjcraft/chunkdownloader/webdav/DavListing.java src/test/java/org/xjcraft/chunkdownloader/webdav/DavListingTest.java
git commit -m "feat: parse WebDAV PROPFIND responses" -m "ree.zhu@hairobotics.com"
```

---

### Task 5: WebDavPaths（路径拼接、编码、公开链接）

**Files:**
- Create: `src/main/java/org/xjcraft/chunkdownloader/webdav/WebDavPaths.java`
- Test: `src/test/java/org/xjcraft/chunkdownloader/webdav/WebDavPathsTest.java`

- [ ] **Step 1: 写失败的测试**

`src/test/java/org/xjcraft/chunkdownloader/webdav/WebDavPathsTest.java`：

```java
package org.xjcraft.chunkdownloader.webdav;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class WebDavPathsTest {

    @Test
    public void joinRootAndRelative() {
        assertEquals(
                "/backup/mc-debian/MainLand/dimensions/minecraft/overworld/region/r.0.0.mca",
                WebDavPaths.join("/backup/mc-debian",
                        "MainLand/dimensions/minecraft/overworld/region/r.0.0.mca"));
    }

    @Test
    public void joinToleratesSlashes() {
        assertEquals("/backup/mc-debian/MainLand/r.1.1.mca",
                WebDavPaths.join("/backup/mc-debian/", "/MainLand/r.1.1.mca"));
    }

    @Test
    public void joinWithEmptyRoot() {
        assertEquals("/MainLand/r.1.1.mca",
                WebDavPaths.join("", "MainLand/r.1.1.mca"));
    }

    @Test
    public void encodePathKeepsSimplePaths() {
        assertEquals("/backup/mc-debian/MainLand/r.0.0.mca",
                WebDavPaths.encodePath("/backup/mc-debian/MainLand/r.0.0.mca"));
    }

    @Test
    public void encodePathEncodesSpacesPerSegment() {
        assertEquals("/backup/my%20dir/a%20b.txt",
                WebDavPaths.encodePath("/backup/my dir/a b.txt"));
    }

    @Test
    public void encodePathEncodesUtf8() {
        assertEquals("/backup/%E4%B8%AD%E6%96%87.txt",
                WebDavPaths.encodePath("/backup/中文.txt"));
    }

    @Test
    public void publicUrlJoinsBaseAndRelative() {
        assertEquals(
                "http://example.com:12468/MainLand/dimensions/minecraft/overworld/region/r.0.0.mca",
                WebDavPaths.publicUrl("http://example.com:12468",
                        "MainLand/dimensions/minecraft/overworld/region/r.0.0.mca"));
    }

    @Test
    public void publicUrlToleratesSlashes() {
        assertEquals("http://example.com:12468/MainLand/r.1.1.mca",
                WebDavPaths.publicUrl("http://example.com:12468/", "/MainLand/r.1.1.mca"));
    }

    @Test
    public void publicUrlHistoryPath() {
        assertEquals("http://example.com:12468/_history/MainLand/region/r.1.1.mca.20261018-2000",
                WebDavPaths.publicUrl("http://example.com:12468",
                        "_history/MainLand/region/r.1.1.mca.20261018-2000"));
    }
}
```

- [ ] **Step 2: 运行确认编译失败**

Run: `"$MVN" -q -Dtest=WebDavPathsTest test`
Expected: COMPILATION ERROR，找不到 `WebDavPaths`

- [ ] **Step 3: 实现**

`src/main/java/org/xjcraft/chunkdownloader/webdav/WebDavPaths.java`：

```java
package org.xjcraft.chunkdownloader.webdav;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * WebDAV 路径与公开下载链接换算。纯函数，不依赖 Bukkit。
 */
public final class WebDavPaths {

    private WebDavPaths() {
    }

    /** 拼接 root 与相对路径，结果以 / 开头且无重复斜杠。 */
    public static String join(String root, String relative) {
        String r = trimSlashes(root);
        String p = trimSlashes(relative);
        String joined = r.isEmpty() ? p : (p.isEmpty() ? r : r + "/" + p);
        return "/" + joined;
    }

    /** 按 '/' 分段做 UTF-8 百分号编码，保留 '/'。 */
    public static String encodePath(String path) {
        String[] segments = path.split("/", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) {
                sb.append('/');
            }
            sb.append(encodeSegment(segments[i]));
        }
        return sb.toString();
    }

    /** 公开下载链接：publicBaseUrl + "/" + relativePath。 */
    public static String publicUrl(String publicBaseUrl, String relativePath) {
        String base = trimSlashes(publicBaseUrl);
        String p = trimSlashes(relativePath);
        if (base.isEmpty()) {
            return "/" + p;
        }
        return base + "/" + p;
    }

    public static String trimSlashes(String s) {
        if (s == null) {
            return "";
        }
        String r = s;
        while (r.startsWith("/")) {
            r = r.substring(1);
        }
        while (r.endsWith("/")) {
            r = r.substring(0, r.length() - 1);
        }
        return r;
    }

    private static String encodeSegment(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new RuntimeException(e);
        }
    }
}
```

- [ ] **Step 4: 运行测试**

Run: `"$MVN" -q -Dtest=WebDavPathsTest test`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add src/main/java/org/xjcraft/chunkdownloader/webdav/WebDavPaths.java src/test/java/org/xjcraft/chunkdownloader/webdav/WebDavPathsTest.java
git commit -m "feat: add WebDavPaths path and public URL helpers" -m "ree.zhu@hairobotics.com"
```

---

### Task 6: WebDavClient（PROPFIND / GET）

**Files:**
- Create: `src/main/java/org/xjcraft/chunkdownloader/webdav/WebDavClient.java`
- Test: `src/test/java/org/xjcraft/chunkdownloader/webdav/WebDavClientTest.java`

- [ ] **Step 1: 写失败的测试**

`src/test/java/org/xjcraft/chunkdownloader/webdav/WebDavClientTest.java`：

```java
package org.xjcraft.chunkdownloader.webdav;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class WebDavClientTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private HttpServer server;
    private WebDavClient client;
    private final AtomicReference<String> method = new AtomicReference<String>();
    private final AtomicReference<String> depth = new AtomicReference<String>();
    private final AtomicReference<String> auth = new AtomicReference<String>();
    private volatile int status = 207;
    private volatile String body = "";

    @Before
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                method.set(exchange.getRequestMethod());
                depth.set(exchange.getRequestHeaders().getFirst("Depth"));
                auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
                byte[] out = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, out.length == 0 ? -1 : out.length);
                if (out.length > 0) {
                    OutputStream os = exchange.getResponseBody();
                    os.write(out);
                    os.close();
                }
                exchange.close();
            }
        });
        server.start();
        client = new WebDavClient("http://127.0.0.1:" + server.getAddress().getPort(),
                "reezhu", "secret");
    }

    @After
    public void tearDown() {
        server.stop(0);
    }

    private static String fileResponse(String href) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n"
                + "<D:multistatus xmlns:D=\"DAV:\">\n"
                + "<D:response><D:href>" + href + "</D:href>"
                + "<D:propstat><D:prop><D:getcontentlength>42</D:getcontentlength>"
                + "<D:resourcetype/></D:prop><D:status>HTTP/1.1 200 OK</D:status>"
                + "</D:propstat></D:response>\n"
                + "</D:multistatus>";
    }

    private static String dirResponse(String href, String childHref) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n"
                + "<D:multistatus xmlns:D=\"DAV:\">\n"
                + "<D:response><D:href>" + href + "</D:href>"
                + "<D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype>"
                + "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>\n"
                + "<D:response><D:href>" + childHref + "</D:href>"
                + "<D:propstat><D:prop><D:getcontentlength>7</D:getcontentlength>"
                + "<D:resourcetype/></D:prop><D:status>HTTP/1.1 200 OK</D:status>"
                + "</D:propstat></D:response>\n"
                + "</D:multistatus>";
    }

    @Test
    public void statSendsPropfindDepthZeroWithBasicAuth() throws IOException {
        status = 207;
        body = fileResponse("/backup/mc-debian/MainLand/r.0.0.mca");
        DavEntry entry = client.stat("/backup/mc-debian/MainLand/r.0.0.mca");
        assertNotNull(entry);
        assertEquals("r.0.0.mca", entry.getName());
        assertEquals(42L, entry.getSize());
        assertEquals("PROPFIND", method.get());
        assertEquals("0", depth.get());
        assertEquals("Basic " + Base64.getEncoder().encodeToString(
                "reezhu:secret".getBytes(StandardCharsets.UTF_8)), auth.get());
    }

    @Test
    public void statReturnsNullOn404() throws IOException {
        status = 404;
        body = "";
        assertNull(client.stat("/backup/mc-debian/MainLand/missing.mca"));
    }

    @Test
    public void listSendsDepthOneAndExcludesSelf() throws IOException {
        status = 207;
        body = dirResponse("/backup/mc-debian/_history/MainLand/",
                "/backup/mc-debian/_history/MainLand/r.0.0.mca.20261018-2000");
        List<DavEntry> entries = client.list("/backup/mc-debian/_history/MainLand");
        assertEquals(1, entries.size());
        assertEquals("r.0.0.mca.20261018-2000", entries.get(0).getName());
        assertEquals("1", depth.get());
    }

    @Test
    public void listReturnsEmptyOn404() throws IOException {
        status = 404;
        body = "";
        assertTrue(client.list("/backup/mc-debian/_history/missing").isEmpty());
    }

    @Test
    public void propfindErrorStatusThrows() {
        status = 500;
        body = "";
        try {
            client.stat("/backup/mc-debian/x");
            fail("expected IOException");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("500"));
        }
    }

    @Test
    public void downloadWritesFileAndReturnsBytes() throws IOException {
        status = 200;
        body = "hello-region";
        File target = tmp.newFile("r.0.0.mca.tmp");
        long written = client.download("/backup/mc-debian/MainLand/r.0.0.mca", target);
        assertEquals(12L, written);
        assertEquals("hello-region",
                new String(Files.readAllBytes(target.toPath()), StandardCharsets.UTF_8));
        assertEquals("GET", method.get());
    }

    @Test
    public void downloadThrowsOn401() {
        status = 401;
        body = "";
        try {
            client.download("/backup/mc-debian/MainLand/r.0.0.mca",
                    new File(tmp.getRoot(), "x.tmp"));
            fail("expected IOException");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("401"));
        }
    }
}
```

- [ ] **Step 2: 运行确认编译失败**

Run: `"$MVN" -q -Dtest=WebDavClientTest test`
Expected: COMPILATION ERROR，找不到 `WebDavClient`

- [ ] **Step 3: 实现**

`src/main/java/org/xjcraft/chunkdownloader/webdav/WebDavClient.java`：

```java
package org.xjcraft.chunkdownloader.webdav;

import org.xjcraft.chunkdownloader.config.WebDavConfig;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 最小 WebDAV 客户端：只做 PROPFIND（Depth 0/1）与 GET。
 * 使用 JDK 内置 HttpClient，Basic 认证预置 Authorization 头。
 */
public class WebDavClient {

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    static final Duration PROPFIND_TIMEOUT = Duration.ofSeconds(30);
    static final Duration DOWNLOAD_TIMEOUT = Duration.ofMinutes(30);

    private final String baseUrl;
    private final String user;
    private final String password;

    public WebDavClient(WebDavConfig cfg) {
        this(cfg.getBaseUrl(), cfg.getUser(), cfg.getPassword());
    }

    public WebDavClient(String baseUrl, String user, String password) {
        String b = baseUrl == null ? "" : baseUrl.trim();
        while (b.endsWith("/")) {
            b = b.substring(0, b.length() - 1);
        }
        this.baseUrl = b;
        this.user = user == null ? "" : user;
        this.password = password == null ? "" : password;
    }

    public boolean isConfigured() {
        return !baseUrl.isEmpty() && !user.isEmpty() && !password.isEmpty();
    }

    /** PROPFIND Depth 0；404 返回 null。 */
    public DavEntry stat(String absolutePath) throws IOException {
        requireConfigured();
        List<DavEntry> entries = propfind(absolutePath, "0");
        return entries.isEmpty() ? null : entries.get(0);
    }

    /** PROPFIND Depth 1；排除目录自身；404 返回空列表。 */
    public List<DavEntry> list(String absoluteDir) throws IOException {
        requireConfigured();
        String target = normalizeDirPath(absoluteDir);
        List<DavEntry> entries = propfind(target, "1");
        List<DavEntry> result = new ArrayList<DavEntry>();
        for (DavEntry e : entries) {
            if (normalizeDirPath(e.getHref()).equals(target)) {
                continue;
            }
            result.add(e);
        }
        return result;
    }

    /** GET 流式写文件；非 2xx 抛 IOException；返回写入字节数。 */
    public long download(String absolutePath, File target) throws IOException {
        requireConfigured();
        URI uri = URI.create(baseUrl + WebDavPaths.encodePath(absolutePath));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(DOWNLOAD_TIMEOUT)
                .header("Authorization", basicAuth())
                .GET()
                .build();
        HttpResponse<InputStream> response;
        try {
            response = newClient().send(request,
                    HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("WebDAV 下载被中断", e);
        }
        int code = response.statusCode();
        try (InputStream in = response.body()) {
            if (code / 100 != 2) {
                throw new IOException(statusMessage("GET", code));
            }
            Files.copy(in, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return target.length();
        }
    }

    private List<DavEntry> propfind(String absolutePath, String depth)
            throws IOException {
        URI uri = URI.create(baseUrl + WebDavPaths.encodePath(absolutePath));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(PROPFIND_TIMEOUT)
                .header("Authorization", basicAuth())
                .header("Depth", depth)
                .method("PROPFIND", HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> response;
        try {
            response = newClient().send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("WebDAV 请求被中断", e);
        }
        int code = response.statusCode();
        if (code == 404) {
            return new ArrayList<DavEntry>();
        }
        if (code / 100 != 2) {
            throw new IOException(statusMessage("PROPFIND", code));
        }
        return DavListing.parsePropfind(response.body());
    }

    private static String statusMessage(String method, int code) {
        if (code == 401) {
            return "WebDAV 认证失败 (401)";
        }
        if (code == 403) {
            return "WebDAV 拒绝访问 (403)";
        }
        return "WebDAV " + method + " 失败 (" + code + ")";
    }

    private HttpClient newClient() {
        return HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    private String basicAuth() {
        String raw = user + ":" + password;
        return "Basic " + Base64.getEncoder()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private void requireConfigured() throws IOException {
        if (!isConfigured()) {
            throw new IOException("WebDAV 未配置: 缺少 baseUrl/user/password");
        }
    }

    private static String normalizeDirPath(String path) {
        String p = path == null ? "" : path.trim();
        if (p.startsWith("http://") || p.startsWith("https://")) {
            try {
                String uriPath = URI.create(p).getPath();
                if (uriPath != null) {
                    p = uriPath;
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        while (p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }
}
```

- [ ] **Step 4: 运行测试**

Run: `"$MVN" -q -Dtest=WebDavClientTest test`
Expected: PASS（若 `listSendsDepthOneAndExcludesSelf` 失败，检查 `normalizeDirPath` 是否把 `/backup/.../MainLand/` 与 `/backup/.../MainLand` 归一成同一串）

- [ ] **Step 5: Commit**

```bash
git add src/main/java/org/xjcraft/chunkdownloader/webdav/WebDavClient.java src/test/java/org/xjcraft/chunkdownloader/webdav/WebDavClientTest.java
git commit -m "feat: add WebDavClient for PROPFIND and GET" -m "ree.zhu@hairobotics.com"
```

---

### Task 7: RemoteBackupClient 接口 + FtpsClient 适配 + WebDavRollbackClient

**Files:**
- Create: `src/main/java/org/xjcraft/chunkdownloader/rollback/RemoteBackupClient.java`
- Modify: `src/main/java/org/xjcraft/chunkdownloader/rollback/FtpsClient.java`
- Create: `src/main/java/org/xjcraft/chunkdownloader/rollback/WebDavRollbackClient.java`
- Test: `src/test/java/org/xjcraft/chunkdownloader/rollback/WebDavRollbackClientTest.java`

- [ ] **Step 1: 写失败的测试**

`src/test/java/org/xjcraft/chunkdownloader/rollback/WebDavRollbackClientTest.java`：

```java
package org.xjcraft.chunkdownloader.rollback;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.xjcraft.chunkdownloader.webdav.WebDavClient;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class WebDavRollbackClientTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private HttpServer server;
    private WebDavRollbackClient client;
    private volatile String body = "";

    @Before
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                byte[] out = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, out.length == 0 ? -1 : out.length);
                if (out.length > 0) {
                    OutputStream os = exchange.getResponseBody();
                    os.write(out);
                    os.close();
                }
                exchange.close();
            }
        });
        server.start();
        client = new WebDavRollbackClient(new WebDavClient(
                "http://127.0.0.1:" + server.getAddress().getPort(), "u", "p"));
    }

    @After
    public void tearDown() {
        server.stop(0);
    }

    @Test
    public void listMapsFilesToRemoteEntriesAndSkipsCollections() throws IOException {
        body = "<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n"
                + "<D:multistatus xmlns:D=\"DAV:\">\n"
                + "<D:response><D:href>/backup/_history/MainLand/</D:href>"
                + "<D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype>"
                + "</D:prop></D:propstat></D:response>\n"
                + "<D:response><D:href>/backup/_history/MainLand/sub/</D:href>"
                + "<D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype>"
                + "</D:prop></D:propstat></D:response>\n"
                + "<D:response><D:href>/backup/_history/MainLand/r.0.0.mca.20261018-2000</D:href>"
                + "<D:propstat><D:prop><D:getcontentlength>1234</D:getcontentlength>"
                + "<D:resourcetype/></D:prop></D:propstat></D:response>\n"
                + "</D:multistatus>";
        List<RemoteEntry> entries = client.list("/backup/_history/MainLand");
        assertEquals(1, entries.size());
        assertEquals("r.0.0.mca.20261018-2000", entries.get(0).getName());
        assertEquals(1234L, entries.get(0).getSize());
    }

    @Test
    public void downloadDelegatesToWebDavGet() throws IOException {
        body = "region-bytes";
        File target = tmp.newFile("r.0.0.mca.tmp");
        long written = client.download("/backup/_history/MainLand/r.0.0.mca.20261018-2000",
                target);
        assertEquals(12L, written);
        assertEquals("region-bytes",
                new String(Files.readAllBytes(target.toPath()), StandardCharsets.UTF_8));
    }

    @Test
    public void isConfiguredDelegates() {
        assertEquals(true, client.isConfigured());
    }
}
```

- [ ] **Step 2: 运行确认编译失败**

Run: `"$MVN" -q -Dtest=WebDavRollbackClientTest test`
Expected: COMPILATION ERROR，找不到 `WebDavRollbackClient` / `RemoteBackupClient`

- [ ] **Step 3: 创建接口**

`src/main/java/org/xjcraft/chunkdownloader/rollback/RemoteBackupClient.java`：

```java
package org.xjcraft.chunkdownloader.rollback;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** 回滚后端抽象：FTPS 与 WebDAV 两种实现。 */
public interface RemoteBackupClient {
    boolean isConfigured();

    List<RemoteEntry> list(String remoteDir) throws IOException;

    long download(String remotePath, File target) throws IOException;
}
```

- [ ] **Step 4: 让 FtpsClient 实现接口**

`src/main/java/org/xjcraft/chunkdownloader/rollback/FtpsClient.java`：
- `import org.xjcraft.chunkdownloader.config.FtpConfig;`（Task 2 已改）
- 类声明 `public class FtpsClient {` → `public class FtpsClient implements RemoteBackupClient {`
- 给 `isConfigured()`、`list(...)`、`download(...)` 加上 `@Override`（可选但推荐）

- [ ] **Step 5: 创建 WebDavRollbackClient**

`src/main/java/org/xjcraft/chunkdownloader/rollback/WebDavRollbackClient.java`：

```java
package org.xjcraft.chunkdownloader.rollback;

import org.xjcraft.chunkdownloader.config.WebDavConfig;
import org.xjcraft.chunkdownloader.webdav.DavEntry;
import org.xjcraft.chunkdownloader.webdav.WebDavClient;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** WebDAV 回滚后端：PROPFIND 列目录 + GET 下载。 */
public class WebDavRollbackClient implements RemoteBackupClient {

    private final WebDavClient client;

    public WebDavRollbackClient(WebDavConfig cfg) {
        this(new WebDavClient(cfg));
    }

    public WebDavRollbackClient(WebDavClient client) {
        this.client = client;
    }

    @Override
    public boolean isConfigured() {
        return client.isConfigured();
    }

    @Override
    public List<RemoteEntry> list(String remoteDir) throws IOException {
        List<RemoteEntry> result = new ArrayList<RemoteEntry>();
        for (DavEntry e : client.list(remoteDir)) {
            if (e.isCollection()) {
                continue;
            }
            result.add(new RemoteEntry(e.getName(), e.getSize(), e.getModify()));
        }
        return result;
    }

    @Override
    public long download(String remotePath, File target) throws IOException {
        return client.download(remotePath, target);
    }
}
```

- [ ] **Step 6: 运行测试**

Run: `"$MVN" -q -Dtest=WebDavRollbackClientTest test`
Expected: PASS

- [ ] **Step 7: Commit**

```bash
git add src/main/java/org/xjcraft/chunkdownloader/rollback/RemoteBackupClient.java src/main/java/org/xjcraft/chunkdownloader/rollback/FtpsClient.java src/main/java/org/xjcraft/chunkdownloader/rollback/WebDavRollbackClient.java src/test/java/org/xjcraft/chunkdownloader/rollback/WebDavRollbackClientTest.java
git commit -m "feat: abstract rollback remote client and add WebDAV implementation" -m "ree.zhu@hairobotics.com"
```

---

### Task 8: RollbackService 后端切换

**Files:**
- Modify: `src/main/java/org/xjcraft/chunkdownloader/rollback/RollbackService.java`

（Task 2 Step 8 已做了一部分最小改动，这里把它整理成最终形态。）

- [ ] **Step 1: 增加后端辅助方法**

在 `RollbackService` 类中加入：

```java
    private static RollbackBackend backend() {
        return RollbackBackend.from(AzureConfig.config.getRollbackBackend());
    }

    private static RemoteBackupClient remoteClient() {
        if (backend() == RollbackBackend.FTPS) {
            return new FtpsClient(FtpConfig.config);
        }
        return new WebDavRollbackClient(WebDavConfig.config);
    }

    private static String remoteRoot() {
        return backend() == RollbackBackend.FTPS
                ? FtpConfig.config.getFtpRollbackRoot()
                : WebDavConfig.config.getRoot();
    }

    private static String notConfiguredMessage() {
        return backend() == RollbackBackend.FTPS
                ? "未配置 FTP 回滚账号" : "未配置 WebDAV 账号";
    }
```

- [ ] **Step 2: 更新 listVersions 与 download**

`listVersions(...)` 中把：

```java
        final FtpsClient client = new FtpsClient(FtpConfig.config);
        if (!client.isConfigured()) {
            callback.done(null, "未配置 FTP 回滚账号");
            return;
        }
```

改为：

```java
        final RemoteBackupClient client = remoteClient();
        if (!client.isConfigured()) {
            callback.done(null, notConfiguredMessage());
            return;
        }
```

并把异步体内的：

```java
                    String historyDir = RollbackPaths.historyDir(
                            FtpConfig.config.getFtpRollbackRoot(), dir);
```

改为：

```java
                    String historyDir = RollbackPaths.historyDir(remoteRoot(), dir);
```

`download(...)` 中把：

```java
        final FtpsClient client = new FtpsClient(FtpConfig.config);
        if (!client.isConfigured()) {
            callback.done(null, "未配置 FTP 回滚账号");
            return;
        }
        final String root = FtpConfig.config.getFtpRollbackRoot();
```

改为：

```java
        final RemoteBackupClient client = remoteClient();
        if (!client.isConfigured()) {
            callback.done(null, notConfiguredMessage());
            return;
        }
        final String root = remoteRoot();
```

`downloadEntities` 的签名由：

```java
    private boolean downloadEntities(FtpsClient client, String root, String regionDir,
                                     String name, String stamp, File target) throws IOException {
```

改为：

```java
    private boolean downloadEntities(RemoteBackupClient client, String root, String regionDir,
                                     String name, String stamp, File target) throws IOException {
```

- [ ] **Step 3: 确认 remoteRegionDir 按后端切换**

把 Task 2 中暂时保留的写法改为（同时补 `import org.xjcraft.chunkdownloader.config.WebDavConfig;`，若尚未导入）：

```java
    /** world 名映射成远端 region 目录；未配置返回 null。 */
    public String remoteRegionDir(String worldName) {
        if (backend() == RollbackBackend.FTPS) {
            return FtpConfig.config.getRollbackWorlds().get(worldName);
        }
        return WebDavConfig.config.getWorlds().get(worldName);
    }
```

并把 `listVersions` / `download` 中两处 `"世界 " + ... + " 未配置 rollbackWorlds"` 文案改为 `"世界 " + ... + " 未配置备份目录映射"`。

- [ ] **Step 4: 编译并跑全量测试**

Run: `"$MVN" test`
Expected: BUILD SUCCESS，全部测试通过

- [ ] **Step 5: Commit**

```bash
git add src/main/java/org/xjcraft/chunkdownloader/rollback/RollbackService.java
git commit -m "feat: select rollback backend by config (WEBDAV default, FTPS optional)" -m "ree.zhu@hairobotics.com"
```

---

### Task 9: CDCommand 的 WEBDAV 分享分支

**Files:**
- Modify: `src/main/java/org/xjcraft/chunkdownloader/CDCommand.java`

- [ ] **Step 1: 在 get() 的异步任务开头增加分支**

在 `CDCommand.get()` 的 `run()` 方法最前面（`if (AzureConfig.config.getShareMethod() == AzureConfig.ShareMethod.HTTP)` 之前）插入：

```java
                if (AzureConfig.config.getShareMethod() == AzureConfig.ShareMethod.WEBDAV) {
                    sendWebDavShare(player, worldName, placeholder);
                    return;
                }
```

- [ ] **Step 2: 添加导入**

在 `CDCommand.java` 顶部补充：

```java
import org.xjcraft.chunkdownloader.config.WebDavConfig;
import org.xjcraft.chunkdownloader.rollback.FtpListing;
import org.xjcraft.chunkdownloader.rollback.RollbackPaths;
import org.xjcraft.chunkdownloader.webdav.DavEntry;
import org.xjcraft.chunkdownloader.webdav.WebDavClient;
import org.xjcraft.chunkdownloader.webdav.WebDavPaths;

import java.io.IOException;
import java.util.ArrayList;
```

（`java.util.List`、`java.util.HashMap` 已存在。）

- [ ] **Step 3: 添加分享方法与 JSON 辅助方法**

在 `CDCommand` 类中加入：

```java
    /**
     * WebDAV 分享：PROPFIND 探测最新版是否存在，存在则发公开下载链接与历史版本链接。
     * 在异步线程调用；tellraw 由 tellRaw() 切回主线程。
     */
    private void sendWebDavShare(final CommandSender player, final String worldName,
                                 final HashMap<String, String> placeholder) {
        final WebDavConfig cfg = WebDavConfig.config;
        final String fname = StringUtil.applyPlaceHolder(cfg.getFname(), placeholder);
        final String dir = RollbackPaths.trimSlashes(
                cfg.getWorlds().getOrDefault(worldName, worldName));
        final String relativePath = dir + "/" + fname;

        WebDavClient client = new WebDavClient(cfg);
        if (!client.isConfigured()) {
            tellRaw(player, jsonText("WebDAV 未配置", "red"));
            return;
        }
        DavEntry latest;
        try {
            latest = client.stat(WebDavPaths.join(cfg.getRoot(), relativePath));
        } catch (IOException e) {
            plugin.getLogger().warning("WebDAV 查询失败: " + e.getMessage());
            tellRaw(player, jsonText("查询失败: " + e.getMessage(), "red"));
            return;
        }
        if (latest == null) {
            tellRaw(player, jsonText("该区块尚未备份（文件不存在）", "yellow"));
            return;
        }
        tellRaw(player, linkJson("点此下载我所在的区块",
                WebDavPaths.publicUrl(cfg.getPublicBaseUrl(), relativePath), "blue"));

        List<String> stamps;
        try {
            List<String> found = new ArrayList<String>();
            for (DavEntry e : client.list(RollbackPaths.historyDir(cfg.getRoot(), dir))) {
                if (e.isCollection()) {
                    continue;
                }
                String stamp = RegionPaths.versionStamp(fname, e.getName());
                if (stamp != null) {
                    found.add(stamp);
                }
            }
            stamps = FtpListing.sortStampsDescending(found.toArray(new String[0]));
        } catch (IOException e) {
            plugin.getLogger().warning("WebDAV 历史版本查询失败: " + e.getMessage());
            tellRaw(player, jsonText("历史版本查询失败: " + e.getMessage(), "red"));
            return;
        }
        if (stamps.isEmpty()) {
            return;
        }
        tellRaw(player, "{\"text\":\"历史记录\",\"color\":\"dark_gray\",\"bold\":true}");
        for (String stamp : stamps) {
            String url = WebDavPaths.publicUrl(cfg.getPublicBaseUrl(),
                    "_history/" + dir + "/" + fname + "." + stamp);
            tellRaw(player, linkJson(prettyStamp(stamp), url, "blue"));
        }
    }

    private void tellRaw(final CommandSender player, final String textJson) {
        plugin.getServer().getScheduler().runTask(plugin, () ->
                plugin.getServer().dispatchCommand(
                        plugin.getServer().getConsoleSender(),
                        String.format("tellraw %s [\"\",%s]", player.getName(), textJson)));
    }

    private static String jsonText(String text, String color) {
        return "{\"text\":\"" + escapeJson(text) + "\",\"color\":\"" + color + "\"}";
    }

    private static String linkJson(String text, String url, String color) {
        return "{\"text\":\"" + escapeJson(text) + "\",\"color\":\"" + color
                + "\",\"bold\":false,\"underlined\":true,\"click_event\":"
                + "{\"action\":\"open_url\",\"url\":\"" + escapeJson(url) + "\"}}";
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
```

- [ ] **Step 4: 编译并跑全量测试**

Run: `"$MVN" test`
Expected: BUILD SUCCESS

- [ ] **Step 5: Commit**

```bash
git add src/main/java/org/xjcraft/chunkdownloader/CDCommand.java
git commit -m "feat: WEBDAV share method with existence check and history links" -m "ree.zhu@hairobotics.com"
```

---

### Task 10: 全量验证与部署说明

**Files:** 无代码改动

- [ ] **Step 1: 跑全量测试并打包**

Run: `"$MVN" test` 和 `"$MVN" package`
Expected: BUILD SUCCESS，生成 `target/ChunkDownloader-1.0-SNAPSHOT-shaded.jar`

- [ ] **Step 2: 对照设计文档逐项核对**

- [ ] `webdav.yml` / `ftp.yml` / `azure.yml` 配置字段与设计文档一致
- [ ] `ShareMethod.WEBDAV` 分支：文件不存在提示、存在发链接、历史版本列表、历史查询失败降级
- [ ] `rollbackBackend` 默认 `WEBDAV`，设为 `FTPS` 时回滚仍走 FTPS（`FtpsClient`）
- [ ] WebDAV 凭据不出现在任何玩家消息/日志里

- [ ] **Step 3: 部署前手工步骤（不提交代码）**

1. 把现网 `plugins/ChunkDownloader/azure.yml` 中的 FTP 分享字段与 FTPS 回滚字段值复制到新生成的 `ftp.yml`
2. 填写 `webdav.yml`：`baseUrl: http://10.2.3.8:12469`、`user`、`password`、`root: /backup/mc-debian`、`publicBaseUrl: http://<公网可达主机>:12468`
3. 启动服务器后确认 `plugins/ChunkDownloader/` 下自动生成 `ftp.yml`、`webdav.yml`
4. 空仓库验收：`/cd my` 应提示“该区块尚未备份（文件不存在）”；`/cd rollback` 应提示“该 region 没有可回滚的历史版本”
5. 备份重新上传后验收：`/cd my` 给出可点击链接与历史记录；`/cd rollback` 能列出并下载版本
