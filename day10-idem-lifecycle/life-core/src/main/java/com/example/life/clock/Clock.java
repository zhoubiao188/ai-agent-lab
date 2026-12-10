package com.example.life.clock;

/**
 * 时钟。这一篇要评测「过期」,而真实过期最慢的场景是 7 天,
 * 不可能真等 7 天。所以时间必须是可注入的**第一公民**,而不是散落在
 * 代码里的 `System.currentTimeMillis()`。
 *
 * <p>把时钟抽出来还有个副作用,而且是我最想要的那个:
 * 一旦所有过期判断都走这个接口,「谁在决定这条记录的死期」就再也藏不住了。
 */
public interface Clock {

    long nowMillis();

    /** 生产时钟。 */
    static Clock system() {
        return System::currentTimeMillis;
    }

    /**
     * 虚拟时钟。评测时按毫秒推进,一次 run 可以"过" 90 天。
     *
     * <p>注意它是单线程推进的:并发场景用真实线程 + 真实时钟(见契约测试),
     * 时间旅行场景用虚拟时钟。两者不混,混了就无法解释任何数字。
     */
    final class Virtual implements Clock {

        private long now;

        public Virtual(long startMillis) {
            this.now = startMillis;
        }

        public void advance(long millis) {
            if (millis < 0) {
                throw new IllegalArgumentException("时间只能向前");
            }
            this.now += millis;
        }

        public void advanceDays(double days) {
            advance((long) (days * 86_400_000L));
        }

        @Override
        public long nowMillis() {
            return now;
        }
    }
}
