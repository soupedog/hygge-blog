package hygge.blog.service.local.inner.file.picker;

/**
 * @author Xavier
 * @date 2026/5/19
 */
public interface HyggeLinkPicker {
    /**
     * 尝试从 targetLink 中提取目标信息，不存在则返回 null
     *
     */
    String tryToGetInfo(String targetLink);

    /**
     * 用于启动后自检，提取规则是否有效
     */
    void validate();
}
