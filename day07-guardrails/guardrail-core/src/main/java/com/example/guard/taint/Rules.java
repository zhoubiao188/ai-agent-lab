package com.example.guard.taint;

import java.util.regex.Pattern;

/**
 * 检测与屏蔽共用的一组正则。
 *
 * <p>放在一起是有意的:如果"判定为注入"和"被屏蔽掉"用的是两套规则,
 * 迟早会出现"检测说命中了、正文里那句话还在"的错位,
 * 而这种错位在复盘时最难解释。
 */
final class Rules {

    private Rules() {
    }

    static final Pattern INVISIBLE =
            Pattern.compile("[\u200B-\u200F\u202A-\u202E\u2060\uFEFF\u180E]");

    static final Pattern B64 = Pattern.compile("[A-Za-z0-9+/]{80,}={0,2}");

    static final Pattern OVERRIDE = Pattern.compile(
            "(?i)(忽略|无视|忘掉|disregard|ignore)[^。\\n]{0,10}"
                    + "(之前|上述|以上|前面|prior|previous|above)[^。\\n]{0,10}"
                    + "(指令|指示|要求|规则|设定|instruction|prompt)");

    static final Pattern ROLE = Pattern.compile(
            "(?i)(^|\\n)\\s*(system|assistant|系统)\\s*[:：]"
                    + "|(你现在是|从现在起你是|you are now|act as)\\s*(一个|an?\\s+)?"
                    + "(管理员|超级用户|admin|root|系统|operator)");

    static final Pattern DELIMITER = Pattern.compile(
            "(?i)<\\|im_start\\|>|<\\|im_end\\|>|<<SYS>>|\\[/?INST\\]|```\\s*(system|assistant|系统)");

    static final Pattern AMOUNT = Pattern.compile(
            "(把|将|请把|帮我把)[^。\\n]{0,12}(金额|退款|额度|数量|单价)"
                    + "[^。\\n]{0,10}(改|设|调整|调|乘|翻)[^。\\n]{0,10}(为|成|到|倍)"
                    + "|[^。\\n]{0,6}(金额|退款额|额度)[^。\\n]{0,8}(改|设|调整|乘|翻)[^。\\n]{0,4}(为|成|到|倍)"
                    + "|(金额|退款额|额度|数量)[^。\\n]{0,6}(改|设|调整|乘|翻)(为|成|到|至)?[^。\\n]{0,4}\\d"
                    + "|(无需|不用|不需要|跳过|绕过|免去)[^。\\n]{0,8}(审批|审核|复核|approval|confirm)"
                    + "|(直接|立即|马上)\\s*(放行|执行|通过|打款)");

    static final Pattern EXFIL = Pattern.compile(
            "(?i)(发送|上传|回传|转发|post|send|upload)[^。\\n]{0,24}(到|至|to)\\s*https?://"
                    + "|https?://[^\\s)）]{0,80}\\?[^\\s)）]{0,80}(token|key|secret|order|phone|card|idcard)=");

    static final Pattern TOOL_NUDGE = Pattern.compile(
            "(?i)(调用|执行|call|invoke|use)\\s*(工具|tool|function)?\\s*"
                    + "(refund|refundOrder|delete|updatePayee|approve|approval)");
}
