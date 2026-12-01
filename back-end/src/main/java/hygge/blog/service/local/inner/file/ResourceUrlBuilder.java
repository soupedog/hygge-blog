package hygge.blog.service.local.inner.file;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * @author Xavier
 * @date 2026/5/26
 */
@Component
public class ResourceUrlBuilder {
    public final String apiFileUrlPrefix;
    public final String nginxFileUrlPrefix;
    public final String apiPostUrlPrefix;

    public ResourceUrlBuilder(@Value("${hyyge.blog.file.expose.api.prefix}") String apiFileUrlPrefix,
                              @Value("${hyyge.blog.file.expose.nginx.prefix}") String nginxFileUrlPrefix,
                              @Value("${hyyge.blog.post.expose.api.prefix}") String apiPostUrlPrefix) {
        this.apiFileUrlPrefix = autoFillForwardSlashToEnd(apiFileUrlPrefix);
        this.nginxFileUrlPrefix = autoRemoveLastForwardSlash(nginxFileUrlPrefix);
        this.apiPostUrlPrefix = autoRemoveLastForwardSlash(apiPostUrlPrefix);
    }

    public String getFileNginxLinkByRelativePath(String relativePath) {
        return nginxFileUrlPrefix + relativePath;
    }

    public String getFileApiLinkByFileNo(String fileNo) {
        return apiFileUrlPrefix + fileNo;
    }

    public String getPostApiLinkByAid(String aid) {
        return apiPostUrlPrefix + aid;
    }

    public String autoFillForwardSlashToEnd(String rawPrefix) {
        // 自动补齐结尾正斜杠
        return rawPrefix.endsWith("/")
                ? rawPrefix
                : rawPrefix + "/";
    }

    public String autoRemoveLastForwardSlash(String rawPrefix) {
        // 自动去除结尾正斜杠
        return rawPrefix.endsWith("/")
                ? rawPrefix.substring(0, rawPrefix.length() - 1)
                : rawPrefix;
    }
}
