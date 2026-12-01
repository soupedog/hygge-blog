package hygge.blog.service.local;

import hygge.blog.common.HyggeRequestContext;
import hygge.blog.common.HyggeRequestTracker;
import hygge.blog.common.mapper.MapToAnyMapper;
import hygge.blog.common.mapper.OverrideMapper;
import hygge.blog.domain.local.bo.BlogSystemCode;
import hygge.blog.domain.local.bo.CacheObjectContainer;
import hygge.blog.domain.local.dto.FileInfoDto;
import hygge.blog.domain.local.dto.FileInfoInfo;
import hygge.blog.domain.local.enums.FileCacheTypeEnum;
import hygge.blog.domain.local.enums.FileTypeEnum;
import hygge.blog.domain.local.enums.UserTypeEnum;
import hygge.blog.domain.local.po.Category;
import hygge.blog.domain.local.po.FileInfo;
import hygge.blog.domain.local.po.User;
import hygge.blog.domain.local.po.base.FileInfoBase;
import hygge.blog.domain.local.po.inner.FileDescription;
import hygge.blog.domain.local.po.view.FileInfoView;
import hygge.blog.repository.database.FileInfoDao;
import hygge.blog.repository.database.FileInfoViewDao;
import hygge.blog.service.local.inner.file.CacheFileKeyKeeper;
import hygge.blog.service.local.inner.file.FileOperationResult;
import hygge.blog.service.local.inner.file.FileOperationTool;
import hygge.blog.service.local.inner.file.ResourceUrlBuilder;
import hygge.blog.service.local.normal.CategoryServiceImpl;
import hygge.blog.service.local.normal.PermissionServiceImpl;
import hygge.blog.service.local.normal.UserServiceImpl;
import hygge.commons.exception.InternalRuntimeException;
import hygge.commons.exception.LightRuntimeException;
import hygge.util.UtilCreator;
import hygge.util.bo.ColumnInfo;
import hygge.util.definition.DaoHelper;
import hygge.util.definition.FileHelper;
import hygge.util.template.HyggeJsonUtilContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.FileCopyUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * @author Xavier
 * @date 2022/8/1
 */
@Service
public class FileServiceImpl extends HyggeJsonUtilContainer {
    private static final FileHelper fileHelper = UtilCreator.INSTANCE.getDefaultInstance(FileHelper.class);
    private static final DaoHelper daoHelper = UtilCreator.INSTANCE.getDefaultInstance(DaoHelper.class);

    private static final List<FileTypeEnum> TYPE_FOR_ALL = collectionHelper.createCollection(FileTypeEnum.values());
    private static final Logger log = LoggerFactory.getLogger(FileServiceImpl.class);

    @Value("${file.root-in-server.path}")
    private String fileRootPath;

    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;
    private final UserServiceImpl userService;
    private final PermissionServiceImpl permissionService;
    private final CategoryServiceImpl categoryService;
    private final FileInfoDao fileInfoDao;
    private final FileInfoViewDao fileInfoViewDao;
    private final ResourceUrlBuilder resourceUrlBuilder;
    private final CacheFileKeyKeeper fileKeyKeeper;
    private final EventServiceImpl eventService;

    private static final Collection<ColumnInfo> forUpdate = new ArrayList<>();

    static {
        forUpdate.add(new ColumnInfo(true, true, "description", null));
        forUpdate.add(new ColumnInfo(true, true, "permissionId", null, Integer.MIN_VALUE, Integer.MAX_VALUE));
        forUpdate.add(new ColumnInfo(true, false, "name", null).toStringColumn(1, 255));
        forUpdate.add(new ColumnInfo(true, false, "fileType", null).toStringColumn(1, 30));
        forUpdate.add(new ColumnInfo(true, false, "fileCacheType", null).toStringColumn(1, 30));
    }

    public FileServiceImpl(NamedParameterJdbcTemplate namedParameterJdbcTemplate, UserServiceImpl userService, PermissionServiceImpl permissionService, CategoryServiceImpl categoryService, FileInfoDao fileInfoDao, FileInfoViewDao fileInfoViewDao, ResourceUrlBuilder resourceUrlBuilder, CacheFileKeyKeeper fileKeyKeeper, EventServiceImpl eventService) {
        this.namedParameterJdbcTemplate = namedParameterJdbcTemplate;
        this.userService = userService;
        this.permissionService = permissionService;
        this.categoryService = categoryService;
        this.fileInfoDao = fileInfoDao;
        this.fileInfoViewDao = fileInfoViewDao;
        this.resourceUrlBuilder = resourceUrlBuilder;
        this.fileKeyKeeper = fileKeyKeeper;
        this.eventService = eventService;
    }

    public String generateFileKey(String fileNo, Integer maxCount) {
        if (fileNo == null || fileNo.isEmpty()) {
            throw new InternalRuntimeException("[fileNo] can't be empty.");
        }
        return fileKeyKeeper.generateFileKeyForFile(fileNo, maxCount);
    }

    public String getFileCacheLink(String fileNo) {
        if (parameterHelper.isEmpty(fileNo)) {
            return null;
        }
        Optional<FileInfoView> fileInfoViewTemp = findFileViewFromDB(fileNo);

        return fileInfoViewTemp.map(this::getFileCacheLink).orElse(null);
    }

    public String getFileCacheLink(FileInfoBase fileInfoBase) {
        if (fileInfoBase == null || fileInfoBase.getFileCacheType().equals(FileCacheTypeEnum.DEFAULT)) {
            return null;
        }

        if (fileInfoBase.getDescription() == null
                || fileInfoBase.getDescription().getNginxLink() == null
                || fileInfoBase.getDescription().getNginxLink().trim().isEmpty()) {
            return null;
        }

        return fileInfoBase.getDescription().getNginxLink();
    }

    public String getFileApiLink(String fileNo) {
        if (parameterHelper.isEmpty(fileNo)) {
            return null;
        }

        return resourceUrlBuilder.getFileApiLinkByFileNo(fileNo);
    }

    public CacheObjectContainer.FileAccessUrl getFileAccessUrl(String fileNo) {
        if (parameterHelper.isEmpty(fileNo)) {
            return null;
        }

        Optional<FileInfoView> fileInfoViewTemp = findFileViewFromDB(fileNo);

        return fileInfoViewTemp.map(this::getFileAccessUrl).orElse(null);
    }

    public CacheObjectContainer.FileAccessUrl getFileAccessUrl(FileInfoBase fileInfoBase) {
        if (fileInfoBase == null) {
            return null;
        }

        boolean isApiLink = false;
        // 优先查缓存文件
        String result = getFileCacheLink(fileInfoBase);

        if (result == null) {
            result = getFileApiLink(fileInfoBase.getFileNo());
            if (!parameterHelper.isEmpty(result)) {
                isApiLink = true;
            }
        }

        if (result == null) {
            return null;
        }

        return CacheObjectContainer.FileAccessUrl.builder()
                .src(result)
                .isPublic(PermissionServiceImpl._PUBLIC.getPermissionId().equals(fileInfoBase.getPermissionId()))
                .isApiLink(isApiLink)
                .build();
    }

    public FileInfoView findFileInfoView(FileTypeEnum fileType, String name, String extension) {
        return fileInfoViewDao.findByFileTypeAndNameAndExtension(fileType, name, extension);
    }

    public List<FileInfoDto> uploadFile(Integer permissionId, String cid, FileTypeEnum fileType, List<MultipartFile> filesList) {
        HyggeRequestContext context = HyggeRequestTracker.getContext();
        User currentUser = context.getCurrentLoginUser();

        Integer actualPermissionId = permissionId;

        if (actualPermissionId == null) {
            switch (fileType) {
                // 句子收藏和系统核心组件默认都是公开可见
                case CORE, QUOTE -> actualPermissionId = PermissionServiceImpl._PUBLIC.getPermissionId();
            }
        }

        if (actualPermissionId == null) {
            if (cid != null) {
                // 目标类别必须存在，权限就以类别为准
                Category category = categoryService.findCategoryByCid(cid, false);
                actualPermissionId = category.getPermissionId();
            } else {
                // 类别不存在，权限默认为仅自己可见
                actualPermissionId = permissionService.getPersonalPermissionIdOfUser(currentUser);
            }
        }

        if (actualPermissionId == null) {
            throw new LightRuntimeException("Please login and try again.", BlogSystemCode.INSUFFICIENT_PERMISSIONS);
        }

        if (!permissionService.isPermissionPassed(actualPermissionId, currentUser, null)) {
            throw new LightRuntimeException(BlogSystemCode.INSUFFICIENT_PERMISSIONS.getPublicMessage(), BlogSystemCode.INSUFFICIENT_PERMISSIONS);
        }

        // 是 PUBLIC 则默认创建缓存拷贝
        boolean needCreateCache = actualPermissionId.equals(PermissionServiceImpl._PUBLIC.getPermissionId());

        List<FileInfoDto> result = new ArrayList<>();

        for (MultipartFile temp : filesList) {
            String fileName = temp.getOriginalFilename();
            if (fileName == null) {
                throw new LightRuntimeException("Please confirm that the file name is not empty.");
            }

            String extension = null;
            // 不带扩展名的文件名
            String name = null;

            int indexOfLastPoint = fileName.lastIndexOf(".");
            if (indexOfLastPoint > 0 && indexOfLastPoint < fileName.length() - 1) {
                extension = fileName.substring(indexOfLastPoint + 1);
                name = fileName.substring(0, indexOfLastPoint);
            }

            if (extension == null) {
                throw new LightRuntimeException("Please confirm the file name has an extension.");
            }

            if (fileInfoViewDao.existsByFileTypeAndNameAndExtension(fileType, name, extension)) {
                throw new LightRuntimeException("File(" + fileName + ") was duplicate.", BlogSystemCode.FAIL_TO_UPLOAD_FILE);
            }

            String fileNo = randomHelper.randomUUID(true);

            try {
                FileInfo fileInfo = new FileInfo();
                fileInfo.setFileNo(fileNo);
                fileInfo.setUserId(currentUser.getUserId());
                fileInfo.setPermissionId(actualPermissionId);
                fileInfo.setExtension(extension);
                fileInfo.setName(name);
                fileInfo.setFileType(fileType);

                if (needCreateCache) {
                    // 文件所属于公开类别则使用 Nginx 创建副本
                    fileInfo.setFileCacheType(FileCacheTypeEnum.NGINX);
                    fileInfo.setDescription(FileDescription.builder()
                            .nginxLink(resourceUrlBuilder.getFileNginxLinkByRelativePath(fileInfo.returnRelativePath()))
                            .build());
                }

                fileInfo.setFileSize(temp.getSize());
                fileInfo.setContent(temp.getBytes());

                // 持久化文件到数据库
                fileInfoDao.save(fileInfo);

                FileInfoDto item = fileInfo.toDto();

                // NGINX 作为静态资源，绝对路径指向 Nginx 根目录即可，将文件拷贝到磁盘
                if (needCreateCache) {
                    createCacheFile(getAbsolutePath(fileInfo), fileInfo);
                }

                // 存在检测 Nginx 缓存，需要在缓存之后再初始化
                initLinkForDto(item);

                // 文件上传者默认有权限，直接发放授权
                if (!PermissionServiceImpl._PUBLIC.getPermissionId().equals(item.getPermissionId())) {
                    item.setApiLink(item.getApiLink() + "?fileKey=" + generateFileKey(fileNo, 1));
                }

                result.add(item);
            } catch (LightRuntimeException le) {
                // 主动抛出的已知异常已经标记了错误原因
                throw le;
            } catch (Exception e) {
                throw new LightRuntimeException("Fail to upload " + fileName + ".", BlogSystemCode.FAIL_TO_UPLOAD_FILE, e);
            }
        }
        return result;
    }

    public void updateFileInfo(String fileNo, Map<String, Object> data) {
        HyggeRequestContext context = HyggeRequestTracker.getContext();
        User currentUser = context.getCurrentLoginUser();

        Optional<FileInfoView> targetFileInfoTemp = fileInfoViewDao.findOne(Example.of(FileInfoView.builder()
                .fileNo(fileNo)
                .build()));

        if (targetFileInfoTemp.isEmpty()) {
            throw new LightRuntimeException("File(" + fileNo + ") was not found.", BlogSystemCode.FAIL_TO_QUERY_FILE);
        }

        FileInfoView fileInfoViewInDB = targetFileInfoTemp.get();
        User owner = userService.findUserByUserId(fileInfoViewInDB.getUserId(), false);

        // 是否有修改权限
        userService.checkUserRightOrHimself(owner, UserTypeEnum.ROOT);

        Integer currentUserId = currentUser.getUserId();
        HashMap<String, Object> finalData = daoHelper.filterOutTheFinalColumns(data, forUpdate, finalDataTemp -> {
            // 过滤成功回调，写回当前操作用户
            finalDataTemp.put("userId", currentUserId);
            return finalDataTemp;
        });

        // 公开可见类型，才允许缓存
        boolean isAllowCaching = PermissionServiceImpl._PUBLIC.getPermissionId().equals(fileInfoViewInDB.getPermissionId());

        Integer permissionId = (Integer) finalData.get("permissionId");
        if (permissionId != null) {
            if (!permissionService.isPermissionPassed(permissionId, currentUser, null)) {
                throw new LightRuntimeException("Please confirm the permissionId is correct.");
            }
            // 用户主动指定了授权类型，需要重新检测
            isAllowCaching = PermissionServiceImpl._PUBLIC.getPermissionId().equals(permissionId);
        }

        FileInfo fileInfoInDB = new FileInfo();
        OverrideMapper.INSTANCE.viewOverrideToPo(fileInfoViewInDB, fileInfoInDB);

        FileInfo newOne = MapToAnyMapper.INSTANCE.mapToFileInfo(finalData);

        OverrideMapper.INSTANCE.overrideToAnother(newOne, fileInfoInDB);

        // 非公开的文章类别不允许创建 Nginx 文件副本
        if (newOne.getFileCacheType() != null && newOne.getFileCacheType().equals(FileCacheTypeEnum.NGINX) && !isAllowCaching) {
            throw new LightRuntimeException("File(" + fileInfoViewInDB.getName() + ") can't be updated to Permission(negative) with FileCacheType.NGINX.", BlogSystemCode.FAIL_TO_UPLOAD_FILE);
        }

        boolean isPathChanged = !fileInfoViewInDB.returnRelativePath().equals(fileInfoInDB.returnRelativePath());

        if (isPathChanged) {
            pathConflictCheck(fileInfoInDB);
        }

        boolean copyTypeChanged = newOne.getFileCacheType() != null && !fileInfoViewInDB.getFileCacheType().equals(newOne.getFileCacheType());

        String nginxLink = resourceUrlBuilder.getFileNginxLinkByRelativePath(fileInfoViewInDB.returnRelativePath());

        if (copyTypeChanged) {
            if (fileInfoViewInDB.getFileCacheType().equals(FileCacheTypeEnum.DEFAULT)) {
                // 无副本切换到有副本，仅新增副本
                Optional<FileInfo> fileInfoTemp = fileInfoDao.findOne(Example.of(FileInfo.builder().fileNo(fileNo).build()));
                if (fileInfoTemp.isEmpty()) {
                    throw new InternalRuntimeException("FileInfo(" + fileNo + ") was not found.");
                }

                fileInfoInDB.setContent(fileInfoTemp.get().getContent());

                // 缓存更新流程允许文件覆盖
                FileOperationTool.copyFile(true, getAbsolutePath(fileInfoInDB), fileInfoInDB.getName(), fileInfoInDB.getContent());

                // 更新 nginx 信息
                fileInfoInDB.getDescription().setNginxLink(nginxLink);
            } else {
                // 有副本切换到无副本，仅删除旧副本
                String oldCachePath = fileRootPath + fileInfoViewInDB.returnRelativePath();
                File oldFile = new File(oldCachePath);
                FileOperationTool.deleteFile(oldFile);

                // 清除 Nginx 相关信息
                fileInfoInDB.getDescription().setNginxLink(null);
            }
        } else {
            if (isPathChanged && fileInfoViewInDB.getFileCacheType().equals(FileCacheTypeEnum.NGINX)) {
                // 未切换副本类型，但文件路径变更了
                // 检测是否存在硬盘副本
                String newCachePath = fileRootPath + fileInfoInDB.returnRelativePath();
                String oldCachePath = fileRootPath + fileInfoViewInDB.returnRelativePath();

                File oldFile = new File(oldCachePath);
                if (oldFile.exists()) {
                    File newFile = new File(newCachePath);
                    // 保障所需文件夹被创建
                    fileHelper.getOrCreateDirectoryIfNotExit(fileRootPath + fileInfoInDB.getFileType().getPath());
                    try {
                        FileCopyUtils.copy(oldFile, newFile);
                        FileOperationTool.deleteFile(oldFile);
                        // 更新 nginx 信息
                        fileInfoInDB.getDescription().setNginxLink(nginxLink);
                        log.info("Copy file({}) to file({}) success.", oldCachePath, newCachePath);
                    } catch (IOException e) {
                        throw new InternalRuntimeException("Fail to copy old file to new space.", BlogSystemCode.FAIL_TO_UPDATE_FILE, e);
                    }
                } else {
                    throw new InternalRuntimeException("Fail to copy old file to new space, oldFile not exist.", BlogSystemCode.FAIL_TO_UPDATE_FILE);
                }
            }
        }

        fileInfoDao.save(fileInfoInDB);
        // 更新默认清空旧查询缓存
        eventService.removeFileLinkCacheByFileNo(false, fileNo);
    }

    public FileInfoDto findFileInfo(String fileNo) {
        Optional<FileInfoView> fileInfoViewTemp = findFileViewFromDB(fileNo);

        if (fileInfoViewTemp.isEmpty()) {
            return null;
        }

        FileInfoView fileInfoView = fileInfoViewTemp.get();
        FileInfoDto resultTempItem = fileInfoView.toDto();
        initLinkForDto(resultTempItem);

        return resultTempItem;
    }

    public FileInfoInfo findFileInfoPageQuery(List<FileTypeEnum> fileTypes, String keywords, Integer currentPage, Integer pageSize) {
        HyggeRequestContext context = HyggeRequestTracker.getContext();
        User currentUser = context.getCurrentLoginUser();

        List<FileTypeEnum> actualFileTypes = fileTypes == null ? TYPE_FOR_ALL : fileTypes;

        List<FileInfoDto> fileInfoDtoList = new ArrayList<>();
        List<Integer> activePermissionIdList = permissionService.getActivePermissionIdListOfUser(currentUser, null);

        Sort sort = Sort.by(Sort.Order.desc("createTs"));
        Pageable pageable = PageRequest.of(currentPage - 1, pageSize, sort);

        Page<FileInfoView> resultTemp;
        if (parameterHelper.isEmpty(keywords)) {
            resultTemp = fileInfoViewDao.findFileInfoViewByFileTypeInAndPermissionIdIn(
                    actualFileTypes,
                    activePermissionIdList,
                    pageable
            );
        } else {
            resultTemp = fileInfoViewDao.findFileInfoViewByNameLikeAndFileTypeInAndPermissionIdIn(
                    "%" + keywords + "%",
                    actualFileTypes,
                    activePermissionIdList,
                    pageable
            );
        }

        resultTemp.stream().forEach(item -> {
            FileInfoDto resultTempItem = item.toDto();
            initLinkForDto(resultTempItem);
            fileInfoDtoList.add(resultTempItem);
        });

        return FileInfoInfo.builder()
                .fileInfoList(fileInfoDtoList)
                .totalCount(resultTemp.getTotalElements())
                .build();
    }

    private void initLinkForDto(FileInfoDto dto) {
        // 初始化 API 链接
        dto.setApiLink(resourceUrlBuilder.getFileApiLinkByFileNo(dto.getFileNo()));
        // 检测是否存在硬盘副本
        String cachePath = fileRootPath + dto.getRelativePath();
        File file = new File(cachePath);
        if (file.exists()) {
            dto.setCacheLink(resourceUrlBuilder.getFileNginxLinkByRelativePath(dto.getRelativePath()));
        }
    }

    public void initFileKeyIfNecessaryForDto(FileInfoDto fileInfoDto, Integer accessCountMin) {
        if (fileInfoDto != null
                && !PermissionServiceImpl._PUBLIC.getPermissionId().equals(fileInfoDto.getPermissionId())
                && accessCountMin != null
                && accessCountMin > 0) {
            fileInfoDto.setApiLink(fileInfoDto.getApiLink() + "?fileKey=" + generateFileKey(fileInfoDto.getFileNo(), accessCountMin));
        }
    }

    @Transactional
    public <T extends FileInfoBase> int updateFileCacheLink(List<T> targetList) {
        if (targetList == null || targetList.isEmpty()) {
            return 0;
        }

        int totalAffected;
        String sql = "UPDATE file_info SET " +
                "fileCacheType = :cacheType, " +
                "description = JSON_SET(COALESCE(description, '{}'), '$.nginxLink', :cacheLink) " +
                "WHERE fileNo = :fileNo";

        SqlParameterSource[] batch = targetList.stream()
                .map(fileInfoBase -> new MapSqlParameterSource()
                        .addValue("fileNo", fileInfoBase.getFileNo())
                        .addValue("cacheType", fileInfoBase.getFileCacheType().getValue())
                        .addValue("cacheLink", resourceUrlBuilder.getFileNginxLinkByRelativePath(fileInfoBase.returnRelativePath())))
                .toArray(SqlParameterSource[]::new);

        int[] updateCounts = namedParameterJdbcTemplate.batchUpdate(sql, batch);

        totalAffected = Arrays.stream(updateCounts).sum();

        return totalAffected;
    }

    public boolean createFileCopyFromDBToHardDisk(boolean forceOverWrite, String fileNo) {
        Optional<FileInfo> fileInfoTemp = findFileFromDB(fileNo);

        if (fileInfoTemp.isEmpty()) {
            log.warn("FileInfo({}) was empty.", fileNo);
            return false;
        }

        FileInfo fileInfo = fileInfoTemp.get();

        FileOperationResult copyResult = FileOperationTool.copyFile(forceOverWrite, getAbsolutePath(fileInfo), fileInfo.getName(), fileInfo.getContent());

        boolean result = copyResult.isSuccess();

        if (result) {
            fileInfoDao.updateFileCacheLink(fileNo, FileCacheTypeEnum.NGINX, resourceUrlBuilder.getFileNginxLinkByRelativePath(fileInfo.returnRelativePath()));
        }

        if (!forceOverWrite) {
            if (!result) {
                log.info(copyResult.getMsg());
            }
        }
        return result;
    }

    public void deleteFile(String fileNo) {
        Optional<FileInfoView> fileInfoViewTemp = fileInfoViewDao.findOne(Example.of(FileInfoView.builder().fileNo(fileNo).build()));

        fileInfoViewTemp.ifPresent((fileInfoView) -> {

            deleteFileInHardDisk(fileInfoView);

            long affectedRows = fileInfoDao.deleteByFileNo(fileNo);
            if (affectedRows > 0) {
                log.info("delete file({}) success, affected rows:{}.", fileInfoView.getName(), affectedRows);
            }
            // 删除默认清空旧查询缓存
            eventService.removeFileLinkCacheByFileNo(false, fileNo);
        });
    }

    public void deleteFileInHardDisk(FileInfoBase fileInfoBase) {
        // 检测是否存在硬盘副本
        String cachePath = fileRootPath + fileInfoBase.toDto().getRelativePath();

        File file = new File(cachePath);
        if (file.exists()) {
            FileOperationTool.deleteFile(file);
        }
    }

    public Optional<FileInfo> findFileFromDB(String fileNo) {
        return fileInfoDao.findOne(Example.of(FileInfo.builder().fileNo(fileNo)
                .build()));
    }

    public Optional<FileInfoView> findFileViewFromDB(String fileNo) {
        return fileInfoViewDao.findOne(Example.of(FileInfoView.builder().fileNo(fileNo)
                .build()));
    }

    public void pathConflictCheck(FileInfoBase newFile) {
        Sort sort = Sort.by(Sort.Order.asc("createTs"));
        Pageable pageable = PageRequest.of(0, 1, sort);

        Page<FileInfoView> conflictResultTemp = fileInfoViewDao.findAll(Example.of(FileInfoView.builder()
                .fileType(newFile.getFileType())
                .name(newFile.getName())
                .extension(newFile.getExtension())
                .build()), pageable);

        long conflictCount = conflictResultTemp.getTotalElements();

        if (conflictCount > 1L) {
            // 超过 1 个已存在的冲突必然冲突
            throw new LightRuntimeException("File(" + newFile.getName() + ") was duplicate.", BlogSystemCode.FAIL_TO_UPLOAD_FILE);
        } else if (conflictCount == 1L && conflictResultTemp.get().noneMatch(item -> item.getFileNo().equals(newFile.getFileNo()))) {
            // 存在 1 个已存在的冲突且不是自己
            throw new LightRuntimeException("File(" + newFile.getName() + ") was duplicate.", BlogSystemCode.FAIL_TO_UPLOAD_FILE);
        }
    }

    public void createCacheFile(String absolutePath, FileInfo fileInfo) {
        FileOperationResult copyResult = FileOperationTool.copyFile(false, absolutePath, fileInfo.getName(), fileInfo.getContent());
        if (!copyResult.getResultType().equals(FileOperationResult.ResultType.SUCCESS)) {
            if (copyResult.getThrowable() != null) {
                throw new InternalRuntimeException(copyResult.getMsg());
            } else {
                throw new LightRuntimeException(copyResult.getMsg());
            }
        }

        // 更新数据库记录
        String cacheLink = resourceUrlBuilder.getFileNginxLinkByRelativePath(fileInfo.returnRelativePath());
        fileInfoDao.updateFileCacheLink(fileInfo.getFileNo(), FileCacheTypeEnum.NGINX, cacheLink);
    }

    public String getAbsolutePath(FileInfo fileInfo) {
        return fileRootPath + fileInfo.getFileType().getPath() + fileInfo.getName() + "." + fileInfo.getExtension();
    }
}
