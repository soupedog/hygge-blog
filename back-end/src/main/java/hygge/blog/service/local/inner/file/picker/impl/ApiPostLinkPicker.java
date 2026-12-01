package hygge.blog.service.local.inner.file.picker.impl;

import hygge.blog.service.local.inner.file.picker.HyggeLinkPicker;
import hygge.commons.exception.InternalRuntimeException;
import hygge.util.UtilCreator;
import hygge.util.definition.RandomHelper;
import lombok.extern.slf4j.Slf4j;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 将当前服务 API 暴露的文章链接解析成 aid
 *
 * @author Xavier
 * @date 2026/12/1
 */
@Slf4j
public class ApiPostLinkPicker implements HyggeLinkPicker {
    private final Pattern pattern;
    public final String apiPostUrlPrefix;

    public ApiPostLinkPicker(String apiPostUrlPrefix) {
        String regex = String.format("^%s([0-9a-fA-F]{32})$", Pattern.quote(apiPostUrlPrefix));

        this.pattern = Pattern.compile(regex);
        this.apiPostUrlPrefix = apiPostUrlPrefix;
        validate();
    }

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
        String exampleLink = apiPostUrlPrefix + UtilCreator.INSTANCE.getDefaultInstance(RandomHelper.class).randomUUID(true);
        String fileNo = tryToGetInfo(exampleLink);

        if (fileNo != null) {
            log.info("{} init success! exampleLink:{} → result:{}", this.getClass().getSimpleName(), exampleLink, fileNo);
        } else {
            throw new InternalRuntimeException(this.getClass().getSimpleName() + " init failed.");
        }
    }
}
