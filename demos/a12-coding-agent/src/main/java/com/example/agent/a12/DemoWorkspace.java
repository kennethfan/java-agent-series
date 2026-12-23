package com.example.agent.a12;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A12 演示工作区：生成一个带缺陷的迷你计费项目，供真实模型或测试脚本修复。
 * 不会修改系列仓库本身的源码；默认生成在 demos/target/a12-demo-workspace。
 */
public final class DemoWorkspace {

    private DemoWorkspace() {
    }

    public static Path seed(Path directory) throws IOException {
        if (directory == null) {
            throw new IllegalArgumentException("directory 不能为 null");
        }
        Path root = directory.toAbsolutePath().normalize();
        Files.createDirectories(root);
        writeIfAbsent(root.resolve("README.md"), """
                # Demo Billing Service

                会员折扣规则：
                - VIP 会员且订单金额满 200 元（含），减 30 元；
                - 其他情况不减。

                已知问题：src/main/java/demo/DiscountPolicy.java 的会员折扣阈值与文档不一致。
                src/test/java/demo/DiscountPolicyTest.java 有最小验证场景。
                """);
        writeIfAbsent(root.resolve("docs/policy.md"), """
                # 折扣政策

                - VIP 订单金额 >= 200 元：优惠 30 元。
                - VIP 订单金额 < 200 元：无优惠。
                - 非 VIP：无优惠。
                """);
        writeIfAbsent(root.resolve("src/main/java/demo/DiscountPolicy.java"), """
                package demo;

                public final class DiscountPolicy {

                    private DiscountPolicy() {
                    }

                    public static int discountFor(int amountYuan, boolean vip) {
                        if (vip && amountYuan >= 300) {
                            return 30;
                        }
                        return 0;
                    }
                }
                """);
        writeIfAbsent(root.resolve("src/test/java/demo/DiscountPolicyTest.java"), """
                package demo;

                public final class DiscountPolicyTest {

                    public static void main(String[] args) {
                        if (DiscountPolicy.discountFor(200, true) != 30) {
                            throw new AssertionError("VIP 满 200 应减 30");
                        }
                        if (DiscountPolicy.discountFor(199, true) != 0) {
                            throw new AssertionError("VIP 未满 200 不应减");
                        }
                        if (DiscountPolicy.discountFor(500, false) != 0) {
                            throw new AssertionError("非 VIP 不应减");
                        }
                        System.out.println("DiscountPolicyTest passed");
                    }
                }
                """);
        return root;
    }

    private static void writeIfAbsent(Path file, String content) throws IOException {
        if (Files.exists(file)) {
            return;
        }
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        Files.writeString(file, content);
    }
}
