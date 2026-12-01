package hygge.blog.service.local;

import hygge.blog.service.local.inner.file.ResourceUrlBuilder;
import hygge.blog.service.local.inner.file.picker.impl.ApiFileLinkPicker;
import hygge.blog.service.local.inner.file.picker.impl.ApiPostLinkPicker;
import hygge.blog.service.local.inner.file.picker.impl.NginxFileLinkPicker;
import org.springframework.stereotype.Service;

/**
 * @author Xavier
 * @date 2026/5/21
 */
@Service
public class LinkPickerServiceImpl {
    public final NginxFileLinkPicker nginxFileNoLinkPicker;
    public final ApiFileLinkPicker apiFileNoLinkPicker;
    public final ApiPostLinkPicker apiPostLinkPicker;

    public LinkPickerServiceImpl(ResourceUrlBuilder resourceUrlBuilder, FileServiceImpl fileService) {
        this.apiPostLinkPicker = new ApiPostLinkPicker(resourceUrlBuilder.apiPostUrlPrefix);
        this.nginxFileNoLinkPicker = new NginxFileLinkPicker(resourceUrlBuilder.nginxFileUrlPrefix, fileService);
        this.apiFileNoLinkPicker = new ApiFileLinkPicker(resourceUrlBuilder.apiFileUrlPrefix);
    }
}
