/*
 * Copyright 2015 Sven Meier
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package svenmeier.coxswain.view.charts;

import android.graphics.Canvas;

import com.github.mikephil.charting.animation.ChartAnimator;
import com.github.mikephil.charting.buffer.BarBuffer;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.github.mikephil.charting.interfaces.dataprovider.BarDataProvider;
import com.github.mikephil.charting.interfaces.datasets.IBarDataSet;
import com.github.mikephil.charting.renderer.HorizontalBarChartRenderer;
import com.github.mikephil.charting.utils.Utils;
import com.github.mikephil.charting.utils.ViewPortHandler;

import java.util.List;

/**
 * Draws value labels inside a bar when they fit. For bars too short to contain
 * the label, it is drawn to the right of the bar using the bar's own color.
 */
public class HorizontalValueBarChartRenderer extends HorizontalBarChartRenderer {

    private final float valueOffset = Utils.convertDpToPixel(5f);

    public HorizontalValueBarChartRenderer(BarDataProvider chart, ChartAnimator animator,
                                           ViewPortHandler viewPortHandler) {
        super(chart, animator, viewPortHandler);
    }

    @Override
    public void drawValues(Canvas c) {
        if (!isDrawingValuesAllowed(mChart)) {
            return;
        }

        List<IBarDataSet> dataSets = mChart.getBarData().getDataSets();

        for (int i = 0; i < dataSets.size(); i++) {
            IBarDataSet dataSet = dataSets.get(i);
            if (!shouldDrawValues(dataSet)) {
                continue;
            }

            if (dataSet.isStacked()) {
                // The performance charts never use stacks, keep the default behaviour.
                super.drawValues(c);
                return;
            }

            applyValueTextStyle(dataSet);

            final float halfTextHeight = Utils.calcTextHeight(mValuePaint, "10") / 2f;
            ValueFormatter formatter = dataSet.getValueFormatter();
            BarBuffer buffer = mBarBuffers[i];

            for (int j = 0; j < buffer.buffer.length * mAnimator.getPhaseX(); j += 4) {
                float top = buffer.buffer[j + 1];
                float bottom = buffer.buffer[j + 3];

                if (!mViewPortHandler.isInBoundsTop(top)) {
                    break;
                }
                if (!mViewPortHandler.isInBoundsX(buffer.buffer[j])) {
                    continue;
                }
                if (!mViewPortHandler.isInBoundsBottom(top)) {
                    continue;
                }

                BarEntry entry = dataSet.getEntryForIndex(j / 4);
                String label = formatter.getBarLabel(entry);
                if (label == null || label.length() == 0) {
                    continue;
                }

                float barLeft = buffer.buffer[j];
                float barRight = buffer.buffer[j + 2];
                float textWidth = Utils.calcTextWidth(mValuePaint, label);

                float x;
                int color;
                if (barRight - barLeft >= textWidth + 2 * valueOffset) {
                    // label fits inside the bar
                    x = barRight - textWidth - valueOffset;
                    color = dataSet.getValueTextColor(j / 4);
                } else {
                    // label does not fit, draw it to the right of the bar
                    x = Math.min(barRight + valueOffset,
                            mViewPortHandler.contentRight() - textWidth);
                    color = dataSet.getColor(j / 4);
                }

                drawValue(c, label, x, (top + bottom) / 2f + halfTextHeight, color);
            }
        }
    }
}
