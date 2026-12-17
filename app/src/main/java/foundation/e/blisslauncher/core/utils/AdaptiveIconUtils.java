/*
 * Copyright 2018 /e/.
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
package foundation.e.blisslauncher.core.utils;

public class AdaptiveIconUtils {

    /** Set by core/Style for the circle and square shapes; null = squircle. */
    public static volatile String mask;

    public static String getMaskPath() {
        String m = mask;
        return m != null ? m : "M180.00,90.00L179.91,114.56L179.63,124.13L179.17,131.33L178.53,137.28L177.69,142.42L176.67,146.96L175.45,151.03L174.04,154.70L172.43,158.03L170.61,161.06L168.57,163.81L166.31,166.31L163.81,168.57L161.06,170.61L158.03,172.43L154.70,174.04L151.03,175.45L146.96,176.67L142.42,177.69L137.28,178.53L131.33,179.17L124.13,179.63L114.56,179.91L90.00,180.00L65.44,179.91L55.87,179.63L48.67,179.17L42.72,178.53L37.58,177.69L33.04,176.67L28.97,175.45L25.30,174.04L21.97,172.43L18.94,170.61L16.19,168.57L13.69,166.31L11.43,163.81L9.39,161.06L7.57,158.03L5.96,154.70L4.55,151.03L3.33,146.96L2.31,142.42L1.47,137.28L0.83,131.33L0.37,124.13L0.09,114.56L0.00,90.00L0.09,65.44L0.37,55.87L0.83,48.67L1.47,42.72L2.31,37.58L3.33,33.04L4.55,28.97L5.96,25.30L7.57,21.97L9.39,18.94L11.43,16.19L13.69,13.69L16.19,11.43L18.94,9.39L21.97,7.57L25.30,5.96L28.97,4.55L33.04,3.33L37.58,2.31L42.72,1.47L48.67,0.83L55.87,0.37L65.44,0.09L90.00,0.00L114.56,0.09L124.13,0.37L131.33,0.83L137.28,1.47L142.42,2.31L146.96,3.33L151.03,4.55L154.70,5.96L158.03,7.57L161.06,9.39L163.81,11.43L166.31,13.69L168.57,16.19L170.61,18.94L172.43,21.97L174.04,25.30L175.45,28.97L176.67,33.04L177.69,37.58L178.53,42.72L179.17,48.67L179.63,55.87L179.91,65.44z";
    }
}
