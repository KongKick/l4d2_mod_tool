package net.kick.bis.test.wrench.tree.coupon.material;

/**
 * T —— 请求参数（整棵树共享同一个泛型，这是能组成一棵树的前提）
 *
 * 这里模拟一次"领券请求"：谁（userId）、什么身份（userType）。
 */
public record RequestParameter(String userId, String userType) {
}
