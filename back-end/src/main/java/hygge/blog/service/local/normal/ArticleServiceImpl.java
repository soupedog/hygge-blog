package hygge.blog.service.local.normal;

import hygge.blog.common.HyggeRequestContext;
import hygge.blog.common.HyggeRequestTracker;
import hygge.blog.common.mapper.MapToAnyMapper;
import hygge.blog.common.mapper.OverrideMapper;
import hygge.blog.common.mapper.PoDtoMapper;
import hygge.blog.domain.local.bo.BlogSystemCode;
import hygge.blog.domain.local.dto.ArticleDto;
import hygge.blog.domain.local.dto.inner.ArticleSummaryInfo;
import hygge.blog.domain.local.dto.inner.CategoryTreeInfo;
import hygge.blog.domain.local.enums.BackgroundMusicTypeEnum;
import hygge.blog.domain.local.enums.MediaPlayTypeEnum;
import hygge.blog.domain.local.enums.UserTypeEnum;
import hygge.blog.domain.local.po.Article;
import hygge.blog.domain.local.po.Category;
import hygge.blog.domain.local.po.User;
import hygge.blog.domain.local.po.inner.ArticleConfiguration;
import hygge.blog.repository.database.ArticleDao;
import hygge.blog.service.local.ArticleContentServiceImpl;
import hygge.blog.service.local.CacheServiceImpl;
import hygge.blog.service.local.CacheServiceWithBusinessLogicImpl;
import hygge.blog.service.local.EventServiceImpl;
import hygge.blog.service.local.inner.markdown.MarkdownWordCounter;
import hygge.commons.exception.LightRuntimeException;
import hygge.util.UtilCreator;
import hygge.util.bo.ColumnInfo;
import hygge.util.definition.DaoHelper;
import hygge.util.template.HyggeJsonUtilContainer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * @author Xavier
 * @date 2022/7/24
 */
@Slf4j
@Service
public class ArticleServiceImpl extends HyggeJsonUtilContainer {
    private static final DaoHelper daoHelper = UtilCreator.INSTANCE.getDefaultInstance(DaoHelper.class);
    private final ArticleDao articleDao;
    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;
    private final UserServiceImpl userService;
    private final PermissionServiceImpl permissionService;
    private final CategoryServiceImpl categoryService;
    private final CacheServiceImpl cacheService;
    private final CacheServiceWithBusinessLogicImpl cacheServiceWithBusinessLogic;
    private final EventServiceImpl eventService;
    private final ArticleContentServiceImpl articleContentService;

    private static final Collection<ColumnInfo> forUpdate = new ArrayList<>();

    static {
        forUpdate.add(new ColumnInfo(true, false, "configuration", null));
        forUpdate.add(new ColumnInfo(true, false, "cid", null).toStringColumn(1, 50));
        forUpdate.add(new ColumnInfo(true, false, "title", null).toStringColumn(1, 500));
        forUpdate.add(new ColumnInfo(true, false, "coverFileNo", null).toStringColumn(0, 1000));
        forUpdate.add(new ColumnInfo(true, true, "summary", null).toStringColumn(0, 3000));
        forUpdate.add(new ColumnInfo(true, true, "content", null).toStringColumn(0, Integer.MAX_VALUE));
        forUpdate.add(new ColumnInfo(true, true, "orderGlobal", null, Integer.MIN_VALUE, Integer.MAX_VALUE));
        forUpdate.add(new ColumnInfo(true, true, "orderCategory", null, Integer.MIN_VALUE, Integer.MAX_VALUE));
        forUpdate.add(new ColumnInfo(true, false, "articleState", null).toStringColumn(0, 50));
    }

    public ArticleServiceImpl(ArticleDao articleDao, NamedParameterJdbcTemplate namedParameterJdbcTemplate, UserServiceImpl userService, PermissionServiceImpl permissionService, CategoryServiceImpl categoryService, CacheServiceImpl cacheService, CacheServiceWithBusinessLogicImpl cacheServiceWithBusinessLogic, EventServiceImpl eventService, ArticleContentServiceImpl articleContentService) {
        this.articleDao = articleDao;
        this.namedParameterJdbcTemplate = namedParameterJdbcTemplate;
        this.userService = userService;
        this.permissionService = permissionService;
        this.categoryService = categoryService;
        this.cacheService = cacheService;
        this.cacheServiceWithBusinessLogic = cacheServiceWithBusinessLogic;
        this.eventService = eventService;
        this.articleContentService = articleContentService;
    }

    @Transactional
    public Article createArticle(ArticleDto articleDto) {
        parameterHelper.stringNotEmpty("cid", (Object) articleDto.getCid());
        parameterHelper.stringNotEmpty("title", (Object) articleDto.getTitle());
        parameterHelper.stringNotEmpty("coverFileNo", (Object) articleDto.getCoverFileNo());

        ArticleConfiguration articleConfiguration = articleDto.getConfiguration();
        articleConfigurationValidate(articleConfiguration);

        HyggeRequestContext context = HyggeRequestTracker.getContext();
        User currentUser = context.getCurrentLoginUser();
        userService.checkUserRight(currentUser, UserTypeEnum.ROOT);

        nameConflictCheck(articleDto.getTitle());

        Article article = PoDtoMapper.INSTANCE.dtoToPo(articleDto);
        article.setUserId(currentUser.getUserId());
        article.setAid(randomHelper.randomUUID(true));
        Category category = categoryService.findCategoryByCid(articleDto.getCid(), false);
        article.setCategoryId(category.getCategoryId());
        article.setOrderGlobal(parameterHelper.parseObjectOfNullable("orderGlobal", article.getOrderGlobal(), 0));
        article.setOrderCategory(parameterHelper.parseObjectOfNullable("orderCategory", article.getOrderCategory(), 0));

        contentReplaceForSave(article);

        Article result = articleDao.save(article);

        Integer articleId = result.getArticleId();

        eventService.refreshArticleByArticleId(false, articleId);
        return result;
    }

    private void contentReplaceForSave(Article article) {
        String content = article.getContent();
        if (content == null || content.trim().isEmpty()) {
            article.setWordCount(0);
        } else {
            String newContent = articleContentService.saveStrategy(article);
            article.setContent(newContent);
            article.setWordCount(MarkdownWordCounter.count(article.getContent()));
        }
    }

    @Transactional
    public Article updateArticle(String aid, Map<String, Object> data) {
        parameterHelper.stringNotEmpty("cid", (Object) aid);

        HyggeRequestContext context = HyggeRequestTracker.getContext();
        User currentUser = context.getCurrentLoginUser();
        userService.checkUserRight(currentUser, UserTypeEnum.ROOT);

        HashMap<String, Object> finalData = daoHelper.filterOutTheFinalColumns(data, forUpdate);

        Article articleInDB = articleDao.findArticleByAid(aid);

        Article newOne = MapToAnyMapper.INSTANCE.mapToArticle(finalData);

        String title = (String) finalData.get("title");
        if (title != null && !articleInDB.getTitle().equals(newOne.getTitle())) {
            nameConflictCheck(title);
        }
        String cid = (String) finalData.get("cid");
        if (cid != null) {
            Category category = categoryService.findCategoryByCid(cid, false);
            newOne.setCategoryId(category.getCategoryId());
        }
        if (finalData.containsKey("content")) {
            contentReplaceForSave(newOne);
        }
        if (newOne.getConfiguration() != null) {
            articleConfigurationValidate(newOne.getConfiguration());
        }

        OverrideMapper.INSTANCE.overrideToAnother(newOne, articleInDB);

        // 最笨但是最有效的办法
        if (finalData.containsKey("summary") && parameterHelper.isEmpty(newOne.getSummary())) {
            articleInDB.setSummary(null);
        }
        if (finalData.containsKey("content") && parameterHelper.isEmpty(newOne.getContent())) {
            articleInDB.setContent(null);
        }
        if (finalData.containsKey("orderGlobal") && parameterHelper.isEmpty(newOne.getOrderGlobal())) {
            articleInDB.setOrderGlobal(null);
        }
        if (finalData.containsKey("orderCategory") && parameterHelper.isEmpty(newOne.getOrderCategory())) {
            articleInDB.setOrderCategory(null);
        }

        articleContentService.saveStrategy(articleInDB);

        Article result = articleDao.save(articleInDB);

        Integer articleId = result.getArticleId();
        eventService.refreshArticleByArticleId(false, articleId);

        return result;
    }

    public ArticleSummaryInfo findArticleSummaryInfoByCategoryId(List<Integer> accessibleCategoryIdList, List<Category> accessibleCategoryList, Integer currentUserId, int currentPage, int pageSize) {
        ArticleSummaryInfo result = new ArticleSummaryInfo();
        if (accessibleCategoryIdList.isEmpty()) {
            result.setArticleSummaryList(new ArrayList<>(0));
            return result;
        }

        Page<Article> articleListTemp;
        Sort sort;
        if (accessibleCategoryIdList.size() != 1) {
            sort = Sort.by(Sort.Order.desc("orderGlobal"), Sort.Order.desc("createTs"), Sort.Order.desc("articleId"));
        } else {
            sort = Sort.by(Sort.Order.desc("orderCategory"), Sort.Order.desc("createTs"), Sort.Order.desc("articleId"));
        }

        Pageable pageable = PageRequest.of(currentPage - 1, pageSize, sort);

        if (currentUserId != null) {
            articleListTemp = articleDao.findArticleSummary(accessibleCategoryIdList, currentUserId, pageable);
        } else {
            articleListTemp = articleDao.findArticleSummary(accessibleCategoryIdList, pageable);
        }

        long totalCount = articleListTemp.getTotalElements();

        List<ArticleDto> articleSummaryList = collectionHelper.filterNonemptyItemAsArrayList(false, articleListTemp.getContent(), (item -> {
            ArticleDto articleDto = PoDtoMapper.INSTANCE.poToDto(item);
            if (accessibleCategoryList != null) {
                accessibleCategoryList.stream()
                        .filter(category -> category.getCategoryId().equals(item.getCategoryId()))
                        .findFirst()
                        .ifPresent(category -> articleDto.setCid(category.getCid()));
            }
            // 鉴别并赋值当前用户是否有编辑权限
            if (item.getUserId().equals(currentUserId)) {
                articleDto.setEditable(true);
            }

            initUidAndCoverURL(item.getUserId(), articleDto);

            return articleDto;
        }));

        if (articleSummaryList != null && !articleSummaryList.isEmpty()) {
            // 为全部文章摘要构建类别树
            for (ArticleDto articleDto : articleSummaryList) {
                // 查询出的文章摘要都是允许访问类别下的，所以不会空指针
                Category category = accessibleCategoryList.stream().filter(item -> item.getCid().equals(articleDto.getCid())).findFirst().get();

                CategoryTreeInfo categoryTreeInfo = cacheService.getCategoryTreeFormCurrent(category.getCategoryId());
                articleDto.setCategoryTreeInfo(categoryTreeInfo);
            }

        }
        result.setArticleSummaryList(articleSummaryList);
        result.setTotalCount(totalCount);
        return result;
    }

    public ArticleDto findArticleDetailByAid(boolean isRaw, String aid, boolean pageViewsIncrease) {
        parameterHelper.stringNotEmpty("aid", (Object) aid);

        Article article = articleDao.findArticleByAid(aid);
        if (article == null) {
            return null;
        }

        HyggeRequestContext context = HyggeRequestTracker.getContext();
        User currentUser = context.getCurrentLoginUser();
        String secretKey = context.getObject(HyggeRequestContext.Key.SECRET_KEY);

        Category category = categoryService.findCategoryByCategoryId(article.getCategoryId(), true);
        if (category == null) {
            // 正常数据这个是不可能触发的
            return null;
        }

        if (!permissionService.isPermissionPassed(category.getPermissionId(), currentUser, secretKey)) {
            // 当前用户无权访问
            return null;
        }

        ArticleDto result = PoDtoMapper.INSTANCE.poToDto(article);
        initUidAndCoverURL(article.getUserId(), result);

        result.setCid(category.getCid());

        CategoryTreeInfo categoryTreeInfo = cacheService.getCategoryTreeFormCurrent(category.getCategoryId());
        result.setCategoryTreeInfo(categoryTreeInfo);

        // 如果允许更新浏览量
        if (pageViewsIncrease) {
            // 文章作者是自己
            if (article.getUserId()
                    .equals(Optional.ofNullable(currentUser)
                            .map(User::getUserId)
                            .orElse(null))) {
                increaseSelfViewAsync(article.getArticleId());
            } else {
                // 文章作者不是自己
                increasePageViewsAsync(article.getArticleId());
            }
        }

        // 文本替换(1：该站点受保护文件，发放图片一次性授权 2：本站点文章相对链接替换为全路径链接)
        if (!isRaw) {
            String newContent = articleContentService.exposeStrategy(article);
            result.setContent(newContent);
        }

        return result;
    }

    @Transactional
    public int updateArticleWordCount(List<Article> targetList) {
        if (targetList == null || targetList.isEmpty()) {
            return 0;
        }

        int totalAffected;
        String sql = "UPDATE article SET wordCount = :wordCount WHERE articleId = :articleId";

        SqlParameterSource[] batch = targetList.stream()
                .map(article -> new MapSqlParameterSource()
                        .addValue("articleId", article.getArticleId())
                        .addValue("wordCount", parameterHelper.isEmpty(article.getContent()) ? 0 : MarkdownWordCounter.count(article.getContent()))
                )
                .toArray(SqlParameterSource[]::new);

        int[] updateCounts = namedParameterJdbcTemplate.batchUpdate(sql, batch);

        totalAffected = Arrays.stream(updateCounts).sum();

        return totalAffected;
    }

    public void increaseSelfViewAsync(Integer articleId) {
        CompletableFuture.runAsync(() -> articleDao.increaseSelfView(articleId))
                .exceptionally(e -> {
                    log.error("更新文章(" + articleId + ") 自浏览 失败.", e);
                    return null;
                });
    }

    public void increasePageViewsAsync(Integer articleId) {
        CompletableFuture.runAsync(() -> articleDao.increasePageViews(articleId))
                .exceptionally(e -> {
                    log.error("更新文章(" + articleId + ") 浏览量 失败.", e);
                    return null;
                });
    }


    public void initUidAndCoverURL(Integer userId, ArticleDto dto) {
        if (dto == null) {
            return;
        }

        // userId → uid
        String authorUid = cacheService.userIdToUid(userId);
        if (authorUid != null) {
            dto.setUid(authorUid);
        }
        // fileNo → url
        String fileURL = cacheServiceWithBusinessLogic.getAccessUrlIfPublic(dto.getCoverFileNo());
        if (fileURL != null) {
            dto.setImageSrc(fileURL);
        }
    }

    private void articleConfigurationValidate(ArticleConfiguration articleConfiguration) {
        if (articleConfiguration != null) {
            articleConfiguration.setBackgroundMusicType(parameterHelper.parseObjectOfNullable("backgroundMusicType", articleConfiguration.getBackgroundMusicType(), BackgroundMusicTypeEnum.NONE));
            articleConfiguration.setMediaPlayType(parameterHelper.parseObjectOfNullable("mediaPlayType", articleConfiguration.getMediaPlayType(), MediaPlayTypeEnum.SUGGEST_AUTO_PLAY));

            if (!BackgroundMusicTypeEnum.NONE.equals(articleConfiguration.getBackgroundMusicType())) {
                parameterHelper.stringNotEmpty("src", (Object) articleConfiguration.getSrc());
            }

            if (BackgroundMusicTypeEnum.DEFAULT.equals(articleConfiguration.getBackgroundMusicType())) {
                parameterHelper.stringNotEmpty("name", (Object) articleConfiguration.getName());
                parameterHelper.stringNotEmpty("artist", (Object) articleConfiguration.getArtist());
            }
        }
    }

    public void nameConflictCheck(String title) {
        Article old = articleDao.findArticleByTitle(title);
        if (old != null) {
            throw new LightRuntimeException(String.format("Article(%s) already exists.", title), BlogSystemCode.ARTICLE_ALREADY_EXISTS);
        }
    }

    public Article findArticleByArticleId(Integer articleId, boolean nullable) {
        Optional<Article> resultTemp = articleDao.findById(articleId);
        return checkArticleResult(resultTemp, articleId, nullable);
    }

    private Article checkArticleResult(Optional<Article> articleTemp, Integer articleId, boolean nullable) {
        if (!nullable && articleTemp.isEmpty()) {
            throw new LightRuntimeException(String.format("Article(%d) was not found.", articleId), BlogSystemCode.ARTICLE_NOT_FOUND);
        }
        return articleTemp.orElse(null);
    }
}
