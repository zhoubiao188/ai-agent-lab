package com.example.toolver.catalog;

/**
 * 变更类型。四种,对缓存前缀的破坏程度差一个数量级,所以必须分开量。
 *
 * <p><b>APPEND</b> 追加一个新工具。放尾部时只破最后一个位置,理论上几乎无损;
 * 但如果你把工具块按"域"重排,追加就变成了"插在中间",效果立刻退化成 EDIT。
 *
 * <p><b>EDIT</b> 改一个已有工具的描述或 schema。破在它所在的位置,后面的全废。
 *
 * <p><b>DELETE</b> 删一个工具。同样是位置性破坏,但它多一个副作用:已经钉在
 * 老版本上的会话还会调用它。
 *
 * <p><b>REORDER</b> 整块重排(比如排序从 id 改成按域、或者改成按相关度)。
 * 这是最贵的一种,通常一次就把命中率打到个位数,而且它经常是"顺手改的"。
 */
public enum ChangeType {
    APPEND,
    EDIT,
    DELETE,
    REORDER
}
