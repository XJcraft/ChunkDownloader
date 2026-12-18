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
