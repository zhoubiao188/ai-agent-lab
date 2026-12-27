package com.example.close.bench;

import com.example.close.sim.CloseSim;
import com.example.close.sim.QuietSim;
import com.example.close.sim.SealSim;
import com.example.close.sim.TombstoneSim;

/** 命令行入口:一次把四张表打出来。 */
public final class CloseBench {

    private CloseBench() {
    }

    public static void main(String[] args) {
        System.out.print(CloseSim.formatMatrix(CloseSim.matrix()));
        System.out.print(SealSim.format(SealSim.rows()));
        System.out.print(QuietSim.format(QuietSim.rows()));
        System.out.print(TombstoneSim.format(TombstoneSim.rows()));
    }
}
