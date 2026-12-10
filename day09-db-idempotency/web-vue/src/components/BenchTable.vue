<script setup lang="ts">
import type { BenchRow } from '../api'

defineProps<{ rows: BenchRow[]; loading: boolean }>()
</script>

<template>
  <div>
    <p v-if="loading" class="note">正在跑 15 组评测(60 单 × 12 线程),大概十几秒…</p>
    <table v-else-if="rows.length">
      <thead>
        <tr>
          <th>配置</th>
          <th>剧本</th>
          <th>账本/单</th>
          <th>通知/单</th>
          <th>错乱</th>
          <th>成功</th>
          <th>拒绝</th>
          <th>错误</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="r in rows" :key="r.mode + r.scenario" :class="{ hl: r.mode.startsWith('A4') }">
          <td>{{ r.mode }}</td>
          <td>{{ r.scenario }}</td>
          <td class="num">{{ r.ledgerPerOrder.toFixed(2) }}</td>
          <td class="num" :class="{ bad: r.notifyPerOrder > 1.02, good: r.notifyPerOrder <= 1.02 }">
            {{ r.notifyPerOrder.toFixed(2) }}
          </td>
          <td class="num" :class="{ bad: r.corrupted > 0 }">{{ r.corrupted }}</td>
          <td class="num">{{ r.accepted }}</td>
          <td class="num">{{ r.rejected }}</td>
          <td class="num" :class="{ bad: r.errors > 0 }">{{ r.errors }}</td>
        </tr>
      </tbody>
    </table>
    <p class="note">
      账本一列在 S1/S2 里五档全是 1.00 —— 唯一索引把"钱"锁死了。真正分出水岭的是"通知"和"错乱"两列。
    </p>
  </div>
</template>
