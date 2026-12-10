<script setup lang="ts">
import { computed } from 'vue'
import { resultOf, type OutcomeView } from '../api'

const props = defineProps<{ outcomes: OutcomeView[] }>()

function cls(o: OutcomeView): string {
  if (o.replayed) return 'replay'
  return o.code >= 200 && o.code < 300 ? 'ok' : 'bad'
}

const summary = computed(() => {
  const total = props.outcomes.length
  const ok = props.outcomes.filter((o) => o.code >= 200 && o.code < 300).length
  const replay = props.outcomes.filter((o) => o.replayed).length
  return { total, ok, replay }
})
</script>

<template>
  <div>
    <div class="chips">
      <div v-for="o in outcomes" :key="o.thread" class="chip" :class="cls(o)">
        <div class="row">
          <span class="t">#{{ o.thread }}</span>
          <span class="code" :style="{ color: o.code >= 200 && o.code < 300 ? 'var(--ok)' : 'var(--bad)' }">
            {{ o.code }}
          </span>
        </div>
        <div class="row">
          <span class="res">{{ resultOf(o.body) }}</span>
          <span v-if="o.replayed" class="t">重放</span>
        </div>
      </div>
    </div>
    <p class="note">
      {{ summary.total }} 个请求:{{ summary.ok }} 个成功,其中 {{ summary.replay }} 个是重放(没执行业务)。
    </p>
  </div>
</template>
