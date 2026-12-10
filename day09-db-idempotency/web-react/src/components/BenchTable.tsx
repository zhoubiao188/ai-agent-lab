import type { BenchRow } from '../api'

export default function BenchTable({ rows, loading }: { rows: BenchRow[]; loading: boolean }) {
  if (loading) {
    return <p className="note">正在跑 15 组评测(60 单 × 12 线程),大概十几秒…</p>
  }
  if (!rows.length) {
    return null
  }
  return (
    <div>
      <table>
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
          {rows.map((r) => (
            <tr key={r.mode + r.scenario} className={r.mode.startsWith('A4') ? 'hl' : ''}>
              <td>{r.mode}</td>
              <td>{r.scenario}</td>
              <td className="num">{r.ledgerPerOrder.toFixed(2)}</td>
              <td className={r.notifyPerOrder > 1.02 ? 'num bad' : 'num good'}>
                {r.notifyPerOrder.toFixed(2)}
              </td>
              <td className={r.corrupted > 0 ? 'num bad' : 'num'}>{r.corrupted}</td>
              <td className="num">{r.accepted}</td>
              <td className="num">{r.rejected}</td>
              <td className={r.errors > 0 ? 'num bad' : 'num'}>{r.errors}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="note">
        账本一列在 S1/S2 里五档全是 1.00 —— 唯一索引把"钱"锁死了。真正分出水岭的是"通知"和"错乱"两列。
      </p>
    </div>
  )
}
