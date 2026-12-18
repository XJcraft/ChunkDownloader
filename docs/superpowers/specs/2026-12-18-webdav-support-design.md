# 插件支持 WebDAV 设计

## 背景

备份仓库服务方在原有 FTPS（`home.gugugu.tech:15555`，`/backup/mc-debian`）之外，新增了同一台服务器上的 WebDAV 与公开 HTTP 下载服务，备份仓库已清空、后续会重新上传（目录结构不变）：

```
/backup/mc-debian/<单元>/<相对路径>                      ← 最新版，稳定名
/backup/mc-debian/_history/<单元>/<相对路径>.<YYYYMMDD-HHMM>  ← 历史版本
```

插件目前的能力：

- 分享：`ShareMethod` 有 `ONEDRIVE` / `FTP` / `HTTP` 三种。`FTP` 生成带凭据的 `ftp://` 链接；`HTTP` 用 `HttpConfig`（`http.yml`）拼公开下载链接；`ONEDRIVE` 额外列出历史版本。
- 回滚：`/cd rollback` 通过 FTPS 列 `_history` 并下载选中版本，做 region 文件热替换（见 `2026-10-19-op-hot-rollback-design.md`）。

本次给插件增加 WebDAV 支持，覆盖两块能力：

1. **新的分享方式 `ShareMethod.WEBDAV`**：玩家拿公开下载链接，且像 OneDrive 模式一样列出历史版本。
2. **回滚后端支持 WebDAV**：新增 WebDAV 后端并与 FTPS 并存，默认走 WebDAV。

同时把 FTP / FTPS 相关配置从 `azure.yml` 迁出到独立的 `ftp.yml`，新增 `webdav.yml`。

## 服务可用性验证结论（2026-12-18 实测）

经内网 `10.2.3.8` 验证（`172.17.0.4` 是 Docker 网桥地址，本机不可达）：

| 项目 | 结果 |
|---|---|
| WebDAV `http://10.2.3.8:12469/` | nginx DAV，`DAV: 1`，Basic 认证通过 |
| 支持的方法 | GET / HEAD / PUT / DELETE / MKCOL / COPY / MOVE / PROPFIND / OPTIONS / LOCK / UNLOCK |
| 写操作 | `PUT` 201、`MKCOL` 201、`DELETE` 204 实测通过（探针文件已清理） |
| `PROPFIND` | Depth 1 正常返回子项（`href`、`getcontentlength`、`getlastmodified`、`resourcetype`）；Depth infinity 返回 403 |
| 下载口 `http://10.2.3.8:12468/` | nginx 静态文件，无认证，支持 `Range`（206）与 `Accept-Ranges` |
| 映射关系 | **12468 的根目录 = WebDAV 的 `/backup/mc-debian/`**（实测：WebDAV 写 `/backup/mc-debian/.probe/sub.txt`，12468 用 `/.probe/sub.txt` 取到） |
| 仓库现状 | 空。WebDAV 根下只有空的 `backup/`；FTPS 账号看到的是同一处；旧的 `/backup/mc-debian/` 树不存在，等待重新上传 |

认证凭据由部署方写入 `webdav.yml`，不进入本文档、不进入玩家可见链接。

## 目标

- 新增 `ShareMethod.WEBDAV`：
  - 探测最新版文件是否存在（PROPFIND Depth 0），不存在时提示“尚未备份”
  - 存在时发公开下载链接（`publicBaseUrl` + 相对路径，`open_url`）
  - 列出 `_history/<单元>/<路径>.<戳>` 历史版本，每条给公开下载链接（`open_url`）
- 回滚支持 WebDAV 后端（PROPFIND 列 `_history` + GET 下载），与 FTPS 并存，**默认 WebDAV**，FTPS 保留为可选后端
- FTP / FTPS 配置从 `azure.yml` 迁出到 `ftp.yml`；WebDAV 配置放在新文件 `webdav.yml`
- 编译目标升级到 Java 21，使用 JDK 内置 `java.net.http.HttpClient`，**不新增第三方依赖**

## 非目标

- 不写 WebDAV（插件只做 PROPFIND / GET；上传仍由备份侧脚本负责）
- 不改回滚状态机、token、阶段 B 替换逻辑、`RollbackPaths`、`RollbackFileOps`
- 不做 `azure.yml` → `ftp.yml` 的自动迁移（一次性手工拷贝，仅一台现网服务器）
- 不改变 HTTP 分享方式（`http.yml` 保持不变）
- 不处理服务方 12468 是否暴露 `_history` 的配置问题（见“已知约束”）

## 不变量

- 默认配置下行为不变：`shareMethod` 默认仍为 `ONEDRIVE`。
- `rollbackBackend` 默认 `WEBDAV`；设为 `FTPS` 时行为与改造前完全一致。
- WebDAV 凭据只出现在服务端配置，绝不进入玩家可见链接或日志。
- 分享链路在文件不存在时不算错误，不写 warning 日志。

## 配置设计

### `webdav.yml`（新增 `config/WebDavConfig.java`，`@RConfig(configName = "webdav.yml")`）

```java
@Instance
public static WebDavConfig config = new WebDavConfig();

String baseUrl = "";                 // 插件服务端访问的 WebDAV 地址，如 http://10.2.3.8:12469
String user = "";
String password = "";
String root = "/backup/mc-debian";   // WebDAV 路径前缀；同时是 12468 公开下载的根
String publicBaseUrl = "";           // 玩家下载链接前缀，对应 root，如 http://<公网主机>:12468
String fname = "r.%x%.%y%.mca";
Map<String, String> worlds = new HashMap<String, String>() {{
    put("MainLand", "MainLand/dimensions/minecraft/overworld/region");
    put("MainLand_nether", "MainLand_nether/dimensions/minecraft/the_nether/region");
    put("MainLand_the_end", "MainLand_the_end/dimensions/minecraft/the_end/region");
}};
```

- `worlds` 存“world 名 → 相对 `root` 的目录”（不带 `%s` 模板）：分享时 `dir + "/" + fname`，回滚直接用 `dir`，同一张映射表同时服务分享与回滚。
- `baseUrl` 支持 `http://` 与 `https://`（`java.net.http.HttpClient` 按 URI scheme 处理）。

### `ftp.yml`（新增 `config/FtpConfig.java`，`@RConfig(configName = "ftp.yml")`）

从 `AzureConfig` 原样迁出：

```java
// FTP 分享
String ftpHost = "";
int ftpPort = 21;
String ftpUser = "";
String ftpPassword = "";
String ftpRoot = "";
boolean ftpPassive = true;

// FTPS 回滚
String ftpRollbackUser = "";
String ftpRollbackPassword = "";
String ftpRollbackHost = "";
int ftpRollbackPort = 0;
String ftpRollbackRoot = "";
boolean ftpTrustAllCerts = false;
Map<String, String> rollbackWorlds = ...; // 与现 azure.yml 中的默认值一致
```

### `azure.yml`（`AzureConfig` 变更）

- `ShareMethod { ONEDRIVE, FTP, HTTP, WEBDAV }`，默认仍 `ONEDRIVE`
- 新增 `String rollbackBackend = "WEBDAV";`（取值 `WEBDAV` / `FTPS`）
- 保留：`clientId/clientSecret/tenantId/userId`、`fname`、`worlds`（OneDrive 分享用）、`rollbackTokenTtlSeconds`、`rollbackKickMode`
- 移除 FTP / FTPS 字段（改由 `FtpConfig` 提供）；`FtpUtil`、`FtpsClient`、`RollbackService` 改为读 `FtpConfig.config`

### 部署迁移

手工把现网 `azure.yml` 中的 FTP / FTPS 字段值复制到新生成的 `ftp.yml`，再按需填写 `webdav.yml`。代码不读取旧位置。

## 组件设计

新增包 `org.xjcraft.chunkdownloader.webdav`：

| 组件 | 职责 | 依赖 |
|---|---|---|
| `WebDavClient` | 唯一与 WebDAV 交互的类。由 `WebDavConfig` 构造，持有 baseUrl/user/password。方法见下 | JDK `HttpClient`、`DavListing`、`WebDavPaths` |
| `DavEntry` | `name`（href 末段 URL 解码后的名字）、`collection`（是否目录）、`size`、`modify`（毫秒，可空） | 无 |
| `DavListing` | 纯函数 `parsePropfind(String xml)` → `List<DavEntry>`，命名空间感知 DOM 解析 | JDK DOM |
| `WebDavPaths` | 纯函数：`join(root, relative)`、`encodePath(path)`（按 `/` 分段 UTF-8 编码）、`publicUrl(publicBaseUrl, relativePath)` | 无 |

### `WebDavClient`

```java
boolean isConfigured();                       // baseUrl + user + password 均非空
DavEntry stat(String absolutePath);           // PROPFIND Depth 0；404 返回 null；其他非 2xx 抛 IOException
List<DavEntry> list(String absoluteDir);      // PROPFIND Depth 1；排除目录自身；404 返回空列表
long download(String absolutePath, File target); // GET 流式写文件；非 2xx 抛 IOException；返回写入字节数
```

实现要点：

- 路径参数一律是 **WebDAV 绝对路径**（如 `/backup/mc-debian/...`），由调用方用 `WebDavPaths.join(root, ...)` 或现有 `RollbackPaths` 生成。
- 请求：`HttpRequest.newBuilder(uri).method("PROPFIND", BodyPublishers.noBody())` + `Depth: 0|1` 头。JDK `HttpClient` 原生支持任意方法名。
- 认证：预置 `Authorization: Basic base64(user:password)` 头，避免 401 往返；不在异常消息或日志中输出密码。
- 超时：连接 15s；PROPFIND 请求 30s；下载请求 30 分钟（region 文件可能数百 MB）。
- GET 下载：`BodyHandlers.ofInputStream()` 流式写入 `target`（或 `BodyHandlers.ofFile`），失败时删除半截文件由调用方负责（现有回滚逻辑已处理 `.tmp` 清理）。
- `HttpClient` 实例在单次操作内复用、操作结束即弃（调用频率极低，与 `FtpsClient` 每次新建连接的策略一致）。

### 回滚侧抽象

`rollback` 包新增接口：

```java
public interface RemoteBackupClient {
    boolean isConfigured();
    List<RemoteEntry> list(String remoteDir) throws IOException;
    long download(String remotePath, File target) throws IOException;
}
```

- `FtpsClient implements RemoteBackupClient`（方法签名已完全吻合，仅加 `implements` 并改配置来源为 `FtpConfig`）
- 新增 `WebDavRollbackClient implements RemoteBackupClient`：包装 `WebDavClient`，`list` 结果映射为 `RemoteEntry(name, size, modify)`，`download` 直接转发
- 新增 `RollbackBackend` 枚举（`WEBDAV`、`FTPS`）及纯函数 `from(String)`：忽略大小写解析，未知值或空值回退 `WEBDAV`
- `RollbackService` 改动点：
  - 新增私有工厂 `remoteClient()`：`RollbackBackend.from(AzureConfig.config.getRollbackBackend()) == FTPS` → `new FtpsClient(FtpConfig.config)`；否则 → `new WebDavRollbackClient(WebDavConfig.config)`
  - `remoteRegionDir(world)`：FTPS 读 `FtpConfig.rollbackWorlds`；WebDAV 读 `WebDavConfig.worlds`
  - `root()`：FTPS 读 `FtpConfig.ftpRollbackRoot`；WebDAV 读 `WebDavConfig.root`
  - `downloadEntities(...)` 参数类型由 `FtpsClient` 改为 `RemoteBackupClient`
  - 未配置提示：分别给出“未配置 WebDAV 账号”/“未配置 FTP 回滚账号”
  - `RollbackPaths.historyDir/historyPath` 产出 `/backup/mc-debian/_history/<dir>/<name>.<stamp>`，在 WebDAV 下就是合法的绝对路径，无需改动

## 分享流程（`CDCommand.get()` 新增 `WEBDAV` 分支）

1. 主线程：`fname = applyPlaceHolder(WebDavConfig.fname, {x, y})`；`dir = WebDavConfig.worlds.getOrDefault(worldName, worldName)`（去首尾斜杠）；`relativePath = dir + "/" + fname`
2. 异步任务：
   1. `client = new WebDavClient(WebDavConfig.config)`；`!isConfigured()` → 回主线程 `tellraw` “WebDAV 未配置”，结束
   2. `latest = client.stat(join(root, relativePath))`
   3. `latest == null` → 主线程 `tellraw` 玩家“该区块尚未备份（文件不存在）”，结束
   4. 主线程 `tellraw` 可点击链接：`publicUrl(publicBaseUrl, relativePath)`，`open_url`，文本“点此下载我所在的区块”（蓝色下划线，同 OneDrive 风格）
   5. 历史版本：`client.list(RollbackPaths.historyDir(root, dir))`（复用现有路径换算，产出 `/backup/mc-debian/_history/<dir>`）→ 用 `RegionPaths.versionStamp(fname, entry.name)` 过滤出戳 → `FtpListing.sortStampsDescending` 排序 → 每条主线程 `tellraw` 链接 `publicUrl(publicBaseUrl, "_history/" + dir + "/" + fname + "." + stamp)`（`open_url`）；目录 404 或结果为空则不输出“历史记录”标题
   6. 历史查询失败（异常）但主文件已确认存在 → 仍发送主下载链接，再补一行“历史版本查询失败: <msg>”，并写 warning 日志
   7. 主探测阶段任何异常 → 主线程 `tellraw` “查询失败: <msg>”，写 warning 日志

线程模型与现有 `CDCommand.get()` 一致：异步块只做网络，`tellraw` 一律切回主线程经 console dispatch。

## 回滚流程

与现有设计相同，只是阶段 A 的目录列举与下载走 `RemoteBackupClient`：

- `/cd rollback` → `RollbackService.listVersions` → `remoteClient().list(historyDir)` → 过滤/排序/生成 token（不变）
- `/cd rollback <token> <idx>` → `RollbackService.download` → `remoteClient().download(historyPath)` → 阶段 B 主线程替换（不变）
- 仓库为空时 `list` 返回空列表，现有逻辑提示“该 region 没有可回滚的历史版本”，不进入封锁

## 错误处理汇总

| 场景 | 行为 |
|---|---|
| `stat` 404 | 返回 null；分享提示“尚未备份”，不算错误 |
| `list` 404 | 返回空列表（历史为空；回滚为“无版本”） |
| 401 / 403 / 5xx | 抛 `IOException`，消息带状态码与简短原因（如 `WebDAV 认证失败 (401)`），不含凭据 |
| 连接/读取超时 | 抛 `IOException`，消息带超时说明 |
| XML 解析失败 | 抛 `IOException`（PROPFIND 响应不合法） |
| 分享：未知世界名 | 回退用 `worldName` 作为 `dir`（与现有 OneDrive 分支 `getOrDefault(worldName, worldName)` 一致） |
| 回滚：WebDAV 未配置 | 提示“未配置 WebDAV 账号”，不加锁、不改文件 |

## 安全与已知约束

- WebDAV 凭据只存在服务端 `webdav.yml`，玩家拿到的是 12468 无认证公开链接。
- 12469 当前为内网明文 HTTP，Basic 凭据在局域网明文传输；`baseUrl` 支持 `https://`，服务方将来启用 TLS 时只需改配置。
- 12468 的根目录就是 `/backup/mc-debian`，因此 `_history/` 下的历史文件同样可被公开下载。这是服务方 nginx 配置决定的；若希望只公开最新版，应由服务方在 12468 侧排除 `_history`。

## 测试策略

JUnit 4，沿用现有测试风格：

- `DavListingTest`：用真机抓到的 PROPFIND XML 格式（`D:` 命名空间、`<D:multistatus>`、`<D:response>`、`<D:href>`、`<D:propstat>`）覆盖：
  - 目录自身 / 文件 / 子目录的 `resourcetype` 判定
  - href 含 `%20` 等百分号编码的解码
  - 缺失 `getcontentlength` / `getlastmodified` 的条目
  - 自条目排除逻辑
- `WebDavPathsTest`：`join` 去重斜杠与空 root、`encodePath` 分段编码、`publicUrl` 首尾斜杠处理
- 历史版本过滤与排序：沿用 `RegionPaths.versionStamp` 与 `FtpListing.sortStampsDescending`，补充 `r.0.0.mca.<stamp>` 匹配、其他 region 与非版本后缀不匹配的用例
- `WebDavClientTest`：用 JDK `com.sun.net.httpserver.HttpServer` 起本地假 WebDAV：
  - 断言收到的方法为 `PROPFIND`、`Depth` 头为 `0`/`1`、`Authorization` 头正确
  - `stat` 404 返回 null、`list` 404 返回空列表
  - `download` 落盘字节数与内容正确；非 2xx 抛 `IOException`
- `RollbackService` 后端选择：把 `rollbackBackend` 解析抽为纯函数（如 `RollbackBackend.from(String)` 或 client 工厂中的静态方法），测试默认值与 `FTPS`/`WEBDAV` 切换
- 真实服务验收（手工，不写进自动化）：空仓库时分享提示“尚未备份”、`/cd rollback` 提示无版本；重新上传数据后验证主链接、历史列表链接可直接下载、回滚列版本与下载成功

构建：`pom.xml` 的 `<java.version>` 从 `1.8` 改为 `21`，`mvn test` 全部通过。

## 影响范围

- 新增：`config/WebDavConfig.java`、`config/FtpConfig.java`、`webdav/WebDavClient.java`、`webdav/DavEntry.java`、`webdav/DavListing.java`、`webdav/WebDavPaths.java`、`rollback/RemoteBackupClient.java`、`rollback/WebDavRollbackClient.java` 及对应测试
- 修改：
  - `AzureConfig.java`：枚举加 `WEBDAV`、加 `rollbackBackend`、移除 FTP/FTPS 字段
  - `CDCommand.java`：`get()` 增加 `WEBDAV` 分支
  - `FtpUtil.java`、`FtpsClient.java`：改读 `FtpConfig`
  - `RollbackService.java`：后端选择、目录/root 来源、`downloadEntities` 签名
  - `pom.xml`：`java.version` 1.8 → 21
  - `ChunkDownloader.java`：如 `loadConfigs()` 需要显式注册配置类，则加入 `WebDavConfig` / `FtpConfig`（与 `HttpConfig` 同样方式）
- 不改：`http.yml`/`HttpConfig`、`OneDriveUtil`、`RollbackPaths`、`RollbackFiles`、`RollbackTokenStore`、`RollbackLoginGuard`、`plugin.yml`（无需新权限）
