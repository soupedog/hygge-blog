package hygge.blog.service.local.inner.file.picker.impl;

import hygge.blog.service.local.inner.file.picker.HyggeLinkPicker;
import hygge.commons.exception.InternalRuntimeException;
import hygge.util.UtilCreator;
import hygge.util.definition.RandomHelper;
import lombok.extern.slf4j.Slf4j;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 将当前服务 API 暴露的文件链接解析成 fileNo
 *
 * @author Xavier
 * @date 2025/11/10
 */
@Slf4j
public class ApiFileLinkPicker implements HyggeLinkPicker {
    private final Pattern pattern;
    public final String apiFileUrlPrefix;

    public ApiFileLinkPicker(String apiFileUrlPrefix) {
        String regex = String.format("^%s([0-9a-fA-F]{32})(?:[?#].*)?", Pattern.quote(apiFileUrlPrefix));

        this.pattern = Pattern.compile(regex);
        this.apiFileUrlPrefix = apiFileUrlPrefix;
        validate();
    }

    /**
     * 从 targetLink 中尝试获取 fileNo
     */
    @Override
    public String tryToGetInfo(String targetLink) {
        if (targetLink == null || targetLink.isEmpty()) {
            return null;
        }

        Matcher matcher = pattern.matcher(targetLink);
        if (matcher.find()) {
            return matcher.group(1);
        }

        return null;
    }

    @Override
    public void validate() {
        String exampleLink = apiFileUrlPrefix + UtilCreator.INSTANCE.getDefaultInstance(RandomHelper.class).randomUUID(true);
        String fileNo = tryToGetInfo(exampleLink);

        if (fileNo != null) {
            log.info("{} init success! exampleLink:{} → result:{}", this.getClass().getSimpleName(), exampleLink, fileNo);
        } else {
            throw new InternalRuntimeException(this.getClass().getSimpleName() + " init failed.");
        }
    }
}
