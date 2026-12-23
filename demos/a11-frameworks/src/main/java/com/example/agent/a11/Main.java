package com.example.agent.a11;

import java.util.List;
import java.util.stream.Collectors;

/**
 * A11 离线入口：打印核实过的稳定版本矩阵与 JDK 17/21 过滤结果。
 * 不依赖任何外部框架，不需要 Key；真正的框架实验室在 labs/ 目录，按 README 单独联网构建。
 */
public class Main {

    public static void main(String[] args) {
        System.out.println("=== A11 框架版本矩阵（写作时 Maven Central 稳定版）===");
        for (FrameworkProfile profile : FrameworkCatalog.verified()) {
            System.out.printf("%-12s %-45s Java %d+ [%s]%n",
                    profile.id(), profile.coordinate(), profile.minJava(), profile.kind());
            System.out.println("  适合：" + profile.fit());
            if (!profile.caveat().isBlank()) {
                System.out.println("  注意：" + profile.caveat());
            }
        }
        System.out.println("\nJDK 17 可用：" + ids(FrameworkCatalog.compatibleWith(17)));
        System.out.println("JDK 21 可用：" + ids(FrameworkCatalog.compatibleWith(21)));
        System.out.println("\n框架实验室：demos/a11-frameworks/labs/（首次构建需联网解析依赖）");
        System.out.println("提醒：版本是快照；升级模型/框架版本前，先跑 labs 与 A8 评测回归。");
    }

    private static String ids(List<FrameworkProfile> profiles) {
        return profiles.stream().map(FrameworkProfile::id).collect(Collectors.joining(", "));
    }
}
