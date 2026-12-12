package com.example.toolrag.llm;

import java.util.List;

/** 一次会话(4 轮)。会话边界很重要:粘性工具集只在一个会话内复用。 */
public record Session(String id, String topic, List<Turn> turns) {
}
