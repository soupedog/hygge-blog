package hygge.blog.service.local.inner.markdown.impl;

import hygge.blog.domain.local.po.Article;
import hygge.blog.service.local.inner.file.picker.impl.ApiFileLinkPicker;
import hygge.blog.service.local.inner.file.picker.impl.NginxFileLinkPicker;
import hygge.blog.service.local.inner.markdown.ReplaceCheckResult;
import hygge.blog.service.local.inner.markdown.impl.base.BaseResourceReplacer;
import hygge.commons.exception.UnreachableRuntimeException;

/**
 * @author Xavier
 * @date 2026/5/28
 */
public class ArticleResourceReplacerForSave extends BaseResourceReplacer<Article> {
    private final Article article;
    private final ApiFileLinkPicker apiFileNoLinkPicker;
    private final NginxFileLinkPicker nginxFileNoLinkPicker;

    public ArticleResourceReplacerForSave(Article article, ApiFileLinkPicker apiFileNoLinkPicker, NginxFileLinkPicker nginxFileNoLinkPicker) {
        this.article = article;
        this.apiFileNoLinkPicker = apiFileNoLinkPicker;
        this.nginxFileNoLinkPicker = nginxFileNoLinkPicker;
    }

    @Override
    public boolean isExtendObjectEnable() {
        return true;
    }

    @Override
    public Article getExtendObject() {
        return article;
    }

    @Override
    public ReplaceCheckResult checkResource(String resource) {
        throw new UnreachableRuntimeException();
    }

    @Override
    public ReplaceCheckResult checkResource(String resource, Article extendObject) {
        boolean needReplace = false;
        String newResource = null;

        String fileNo = apiFileNoLinkPicker.tryToGetInfo(resource);

        if (fileNo == null) {
            fileNo = nginxFileNoLinkPicker.tryToGetInfo(resource);
        }

        if (fileNo != null) {
            needReplace = true;
            newResource = fileNo;
        }

        return ReplaceCheckResult.builder()
                .needReplace(needReplace)
                .newResource(newResource)
                .build();
    }
}
