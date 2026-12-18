package net.kick.bis.utils;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 工具类。
 * 职责：以静态方法暴露 Spring 容器的常用能力（取 Bean、读配置、发事件、动态注册/注销 Bean、国际化、当前请求对象）。
 * 使用方：domain 的 Agent 装配流程（RunnerNode 用 getBean 取插件、registerBean 动态注册智能体）；
 *        其他模块按需静态调用。本类自身以 @Component 交给容器管理，借 setApplicationContext 回填静态字段。
 * 注意：本模块 pom 依赖 spring-boot-starter-web，因此工具类与 Web 容器强绑定。
 */

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.NoSuchMessageException;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.annotation.Annotation;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Spring 上下文工具类（参考 Hutool SpringUtil / SpringContextHolder 常用实现）
 * <p>
 * 使用方式：交给 Spring 管理（已标注 @Component）后，即可在任意位置通过静态方法
 * 获取容器中的 Bean、配置属性、发布事件等。
 * <p>
 * 注意：非 Spring 容器创建的对象（如 new 出来的实例）调用本工具时，容器尚未初始化会返回 null。
 *
 * @author xiaofuge
 */

// TODO(重构): 静态字段 applicationContext 承载容器引用，属于全局可变静态状态：多上下文/单测并行时会互相覆盖，且无法通过构造注入替换，建议改为普通 Bean 注入 ApplicationContext。
// @Lazy(false)：application.yml 开启了 spring.main.lazy-initialization=true，若不在启动期强制实例化本 Bean，
// setApplicationContext 不会被回调，静态字段一直为 null；AI 装配链在 ApplicationReadyEvent 阶段
// 静态调用 getBean/registerBean 时就会 NPE。这里必须显式关闭延迟初始化（LazyInitializationBeanFactoryPostProcessor 会尊重显式值）。
@Component
@Lazy(false)
public class SpringUtil implements ApplicationContextAware {

    /** 当前应用的 ApplicationContext */
    private static ApplicationContext applicationContext;

    /**
     * 由 Spring 在容器初始化时回调，把上下文写入静态字段。
     *
     * @param applicationContext 当前容器上下文
     * @throws BeansException 回调失败时抛出
     */
    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        SpringUtil.applicationContext = applicationContext;
    }

    /**
     * 获取 ApplicationContext
     *
     * @return 当前应用上下文，容器未就绪时返回 null
     */
    public static ApplicationContext getApplicationContext() {
        return applicationContext;
    }

    /**
     * 获取 BeanFactory
     *
     * @return BeanFactory，容器未就绪时返回 null
     */
    public static BeanFactory getBeanFactory() {
        return getApplicationContext();
    }

    /**
     * 获取 Environment，用于读取配置属性
     *
     * @return Environment，容器未就绪时返回 null
     */
    public static Environment getEnvironment() {
        ApplicationContext context = getApplicationContext();
        return null == context ? null : context.getEnvironment();
    }

    // ------------------------------------------------------------------ Bean 相关

    /**
     * 按名称获取 Bean
     * <p>
     * 与同类其他方法不同，这里未做空上下文判断：容器未就绪时会抛 NullPointerException。
     *
     * @param name Bean 名称
     * @return Bean 实例
     * @throws BeansException 获取失败时抛出
     */
    public static Object getBean(String name) throws BeansException {
        return getApplicationContext().getBean(name);
    }

    /**
     * 按类型获取 Bean
     *
     * @param <T>  Bean 类型
     * @param type Bean 类型
     * @return Bean 实例
     * @throws BeansException 获取失败或存在多个候选时抛出
     */
    public static <T> T getBean(Class<T> type) throws BeansException {
        return getApplicationContext().getBean(type);
    }

    /**
     * 按名称 + 类型获取 Bean
     *
     * @param name Bean 名称
     * @param type Bean 类型
     * @param <T>  Bean 类型
     * @return Bean 实例
     * @throws BeansException 获取失败时抛出
     */
    public static <T> T getBean(String name, Class<T> type) throws BeansException {
        return getApplicationContext().getBean(name, type);
    }

    /**
     * 获取指定类型的所有 Bean（含 Bean 名称与实例的映射）
     *
     * @param type Bean 类型
     * @param <T>  Bean 类型
     * @return Map<Bean 名称, Bean 实例>，容器未就绪时返回空 Map
     */
    public static <T> Map<String, T> getBeansOfType(Class<T> type) {
        ApplicationContext context = getApplicationContext();
        return null == context ? Collections.emptyMap() : context.getBeansOfType(type);
    }

    /**
     * 获取指定类型所有的 Bean 名称
     *
     * @param type Bean 类型
     * @return Bean 名称列表，容器未就绪时返回空列表
     */
    public static String[] getBeanNamesForType(Class<?> type) {
        ApplicationContext context = getApplicationContext();
        return null == context ? new String[0] : context.getBeanNamesForType(type);
    }

    /**
     * 判断容器中是否包含指定名称的 Bean
     *
     * @param name Bean 名称
     * @return true 包含 / false 不包含（容器未就绪时返回 false）
     */
    public static boolean containsBean(String name) {
        ApplicationContext context = getApplicationContext();
        return null != context && context.containsBean(name);
    }

    /**
     * 判断指定名称的 Bean 是否为单例
     *
     * @param name Bean 名称
     * @return true 单例 / false 非单例（容器未就绪时返回 false）
     */
    public static boolean isSingleton(String name) {
        ApplicationContext context = getApplicationContext();
        return null != context && context.isSingleton(name);
    }

    /**
     * 判断指定名称的 Bean 是否为 Prototype（多例）
     *
     * @param name Bean 名称
     * @return true 多例 / false 非多例（容器未就绪时返回 false）
     */
    public static boolean isPrototype(String name) {
        ApplicationContext context = getApplicationContext();
        return null != context && context.isPrototype(name);
    }

    /**
     * 获取指定名称 Bean 的定义信息
     *
     * @param name Bean 名称
     * @return BeanDefinition，容器不支持或不存在时返回 null
     */
    public static BeanDefinition getBeanDefinition(String name) {
        ApplicationContext context = getApplicationContext();
        if (context instanceof ConfigurableApplicationContext configurableContext) {
            return configurableContext.getBeanFactory().getBeanDefinition(name);
        }
        return null;
    }

    // ------------------------------------------------------------------ 注解相关

    /**
     * 获取容器中所有被指定注解标注的 Bean
     *
     * @param annotationType 注解类型
     * @return Map<Bean 名称, Bean 实例>，容器未就绪时返回空 Map
     */
    public static Map<String, Object> getBeansWithAnnotation(Class<? extends Annotation> annotationType) {
        ApplicationContext context = getApplicationContext();
        return null == context ? Collections.emptyMap() : context.getBeansWithAnnotation(annotationType);
    }

    /**
     * 获取容器中所有被指定注解标注的 Bean，并转换为指定类型
     *
     * @param annotationType 注解类型
     * @param type           Bean 类型
     * @param <T>            Bean 类型
     * @return Map<Bean 名称, Bean 实例>，容器未就绪时返回空 Map
     */
    public static <T> Map<String, T> getBeansWithAnnotation(Class<? extends Annotation> annotationType, Class<T> type) {
        ApplicationContext context = getApplicationContext();
        if (null == context) {
            return Collections.emptyMap();
        }
        return context.getBeansWithAnnotation(annotationType).entrySet().stream()
                .filter(entry -> type.isInstance(entry.getValue()))
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> type.cast(entry.getValue())));
    }

    /**
     * 获取指定 Bean 上指定注解的实例（合并了元注解属性）
     *
     * @param beanName       Bean 名称
     * @param annotationType 注解类型
     * @param <A>            注解类型
     * @return 注解实例，不存在时返回 null
     */
    public static <A extends Annotation> A getAnnotationOnBean(String beanName, Class<A> annotationType) {
        try {
            Class<?> beanClass = getBean(beanName).getClass();
            return AnnotatedElementUtils.findMergedAnnotation(beanClass, annotationType);
        } catch (BeansException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ 事件相关

    /**
     * 发布 Spring 事件
     *
     * @param event 事件对象
     */
    public static void publishEvent(ApplicationEvent event) {
        Objects.requireNonNull(getApplicationContext()).publishEvent(event);
    }

    /**
     * 发布任意对象作为 Spring 事件
     *
     * @param event 事件对象
     */
    public static void publishEvent(Object event) {
        Objects.requireNonNull(getApplicationContext()).publishEvent(event);
    }

    // ------------------------------------------------------------------ 配置属性相关

    /**
     * 读取配置属性（String 类型）
     *
     * @param key 属性键，如 spring.application.name
     * @return 属性值，不存在时返回 null
     */
    public static String getProperty(String key) {
        Environment environment = getEnvironment();
        return null == environment ? null : environment.getProperty(key);
    }

    /**
     * 读取配置属性（String 类型），不存在时返回默认值
     *
     * @param key          属性键
     * @param defaultValue 默认值
     * @return 属性值
     */
    public static String getProperty(String key, String defaultValue) {
        Environment environment = getEnvironment();
        return null == environment ? defaultValue : environment.getProperty(key, defaultValue);
    }

    /**
     * 读取配置属性并转换为指定类型
     *
     * @param key         属性键
     * @param targetType  目标类型，如 Integer.class
     * @param <T>         目标类型
     * @return 属性值，不存在时返回 null
     */
    public static <T> T getProperty(String key, Class<T> targetType) {
        Environment environment = getEnvironment();
        return null == environment ? null : environment.getProperty(key, targetType);
    }

    /**
     * 读取配置属性并转换为指定类型，不存在时返回默认值
     *
     * @param key          属性键
     * @param targetType   目标类型
     * @param defaultValue 默认值
     * @param <T>          目标类型
     * @return 属性值
     */
    public static <T> T getProperty(String key, Class<T> targetType, T defaultValue) {
        Environment environment = getEnvironment();
        return null == environment ? defaultValue : environment.getProperty(key, targetType, defaultValue);
    }

    /**
     * 将指定前缀下的配置项绑定到对象（Spring Boot 特性）
     * <p>
     * 如 @ConfigurationProperties(prefix = "spring.datasource") 的绑定逻辑
     *
     * @param prefix 配置前缀，如 spring.datasource
     * @param target 目标类型
     * @param <T>    目标类型
     * @return 绑定后的对象，绑定失败时返回 null
     */
    public static <T> T bindProperties(String prefix, Class<T> target) {
        Environment environment = getEnvironment();
        if (null == environment) {
            return null;
        }
        try {
            return org.springframework.boot.context.properties.bind.Binder
                    .get(environment)
                    .bind(prefix, org.springframework.boot.context.properties.bind.Bindable.of(target))
                    .get();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 获取应用名称（spring.application.name）
     *
     * @return 应用名称，未配置时返回 null
     */
    public static String getApplicationName() {
        return getProperty("spring.application.name");
    }

    /**
     * 获取当前激活的 Profile
     *
     * @return 当前激活的 Profile，如 dev、test、prod
     */
    public static String getActiveProfile() {
        Environment environment = getEnvironment();
        if (null == environment) {
            return null;
        }
        String[] profiles = environment.getActiveProfiles();
        return Arrays.stream(profiles).findFirst().orElse(StringUtils.arrayToCommaDelimitedString(profiles));
    }

    /**
     * 获取服务端口（server.port）
     *
     * @return 服务端口，未配置时返回 8080
     */
    public static Integer getServerPort() {
        return getProperty("server.port", Integer.class, 8080);
    }

    // ------------------------------------------------------------------ 国际化相关

    /**
     * 获取国际化消息
     *
     * @param code 消息编码
     * @param args 消息参数
     * @return 消息内容
     * @throws NoSuchMessageException 找不到消息时抛出
     */
    public static String getMessage(String code, Object... args) throws NoSuchMessageException {
        return getMessage(code, args, Locale.getDefault());
    }

    /**
     * 获取国际化消息
     *
     * @param code   消息编码
     * @param args   消息参数
     * @param locale 语言环境
     * @return 消息内容
     * @throws NoSuchMessageException 找不到消息时抛出
     */
    public static String getMessage(String code, Object[] args, Locale locale) throws NoSuchMessageException {
        return Objects.requireNonNull(getApplicationContext()).getMessage(code, args, locale);
    }

    /**
     * 获取国际化消息
     *
     * @param resolvable 消息解析对象
     * @param locale     语言环境
     * @return 消息内容
     */
    public static String getMessage(MessageSourceResolvable resolvable, Locale locale) {
        return Objects.requireNonNull(getApplicationContext()).getMessage(resolvable, locale);
    }

    // ------------------------------------------------------------------ Web 相关

    /**
     * 获取当前请求的 HttpServletRequest（仅 Web 环境下有效）
     *
     * @return HttpServletRequest，非 Web 环境或当前线程无请求时返回 null
     */
    public static HttpServletRequest getHttpServletRequest() {
        ServletRequestAttributes attributes = getServletRequestAttributes();
        return null == attributes ? null : attributes.getRequest();
    }

    /**
     * 获取当前请求的 HttpServletResponse（仅 Web 环境下有效）
     *
     * @return HttpServletResponse，非 Web 环境或当前线程无响应时返回 null
     */
    public static HttpServletResponse getHttpServletResponse() {
        ServletRequestAttributes attributes = getServletRequestAttributes();
        return null == attributes ? null : attributes.getResponse();
    }

    /**
     * 获取 ServletRequestAttributes
     *
     * @return ServletRequestAttributes，非 Web 环境时返回 null
     */
    private static ServletRequestAttributes getServletRequestAttributes() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return null;
        }
        return attributes;
    }

    // ------------------------------------------------------------------ 动态注册 Bean

    /**
     * 动态注册一个单例 Bean 到容器
     *
     * @param beanName Bean 名称
     * @param bean     Bean 实例
     */
    public static void registerBean(String beanName, Object bean) {
        ApplicationContext context = getApplicationContext();
        if (!(context instanceof ConfigurableApplicationContext configurableContext)) {
            throw new UnsupportedOperationException("当前 ApplicationContext 不支持动态注册 Bean");
        }
        BeanDefinitionRegistry registry = (BeanDefinitionRegistry) configurableContext.getBeanFactory();
        if (registry.containsBeanDefinition(beanName)) {
            registry.removeBeanDefinition(beanName);
        }
        RootBeanDefinition beanDefinition = new RootBeanDefinition();
        beanDefinition.setTargetType(bean.getClass());
        beanDefinition.setInstanceSupplier(() -> bean);
        registry.registerBeanDefinition(beanName, beanDefinition);
    }

    /**
     * 动态注销容器中的 Bean
     *
     * @param beanName Bean 名称
     */
    public static void unregisterBean(String beanName) {
        ApplicationContext context = getApplicationContext();
        if (!(context instanceof ConfigurableApplicationContext configurableContext)) {
            throw new UnsupportedOperationException("当前 ApplicationContext 不支持动态注销 Bean");
        }
        BeanDefinitionRegistry registry = (BeanDefinitionRegistry) configurableContext.getBeanFactory();
        if (registry.containsBeanDefinition(beanName)) {
            registry.removeBeanDefinition(beanName);
        }
    }

    /**
     * 通过容器初始化一个尚未注册的类（完成依赖注入等初始化动作）
     *
     * @param bean 待初始化的 Bean 实例
     * @return 初始化后的 Bean
     * @throws BeansException 初始化失败时抛出
     */
    public static Object initializeBean(Object bean) throws BeansException {
        ApplicationContext context = Objects.requireNonNull(getApplicationContext());
        AutowireCapableBeanFactory beanFactory = context.getAutowireCapableBeanFactory();
        return beanFactory.initializeBean(bean, bean.getClass().getName());
    }

}
