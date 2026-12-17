#!/usr/bin/env python3
"""Writes Framework7 Icons (MIT) over AntennaPod's drawables. MAP: drawable[:dp] f7name"""
import os, re
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
F7 = os.path.join(R, '../../PearLauncher/tools/f7')
OUT = os.path.join(R, 'ui/common/src/main/res/drawable')
MAP = """
ic_add plus
ic_appearance paintbrush
ic_arrow_down chevron_down
ic_arrow_right_white:14 chevron_right
ic_bug ant
ic_cancel xmark
ic_chapter_next forward_end_fill
ic_chapter_prev backward_end_fill
ic_chart_box chart_bar
ic_chat text_bubble
ic_check checkmark
ic_close xmark
ic_close_white xmark
ic_cloud arrow_2_circlepath
ic_contribute heart
ic_contributors person_2
ic_copy doc_on_doc
ic_delete trash
ic_delete_auto trash_slash
ic_download arrow_down_circle
ic_download_black arrow_down_circle
ic_error exclamationmark_triangle_fill
ic_eye eye
ic_fast_forward:40 goforward_30
ic_fast_rewind:40 gobackward_15
ic_feed antenna_radiowaves_left_right
ic_feed_black antenna_radiowaves_left_right
ic_filter line_horizontal_3_decrease
ic_filter_white line_horizontal_3_decrease
ic_folder folder
ic_history clock
ic_home house_fill
ic_inbox tray
ic_info info_circle
ic_info_white info_circle
ic_key lock
ic_load_more arrow_down
ic_mark_played checkmark_circle
ic_mark_unplayed circle
ic_minus minus
ic_notifications bell
ic_pause:48 pause_fill
ic_pause_black pause_fill
ic_pause_video_white:48 pause_fill
ic_pencil pencil
ic_play_24dp play_fill
ic_play_48dp:48 play_fill
ic_play_48dp_black:48 play_fill
ic_play_video_white:48 play_fill
ic_playback_speed speedometer
ic_playlist_play list_bullet
ic_playlist_play_black list_bullet
ic_policy hand_raised
ic_questionmark question_circle
ic_refresh arrow_clockwise
ic_refresh_black arrow_clockwise
ic_rename pencil
ic_replay arrow_counterclockwise
ic_search search
ic_settings gear
ic_settings_white gear
ic_share square_arrow_up
ic_shuffle shuffle
ic_skip_24dp forward_end_fill
ic_skip_48dp:40 forward_end_fill
ic_sleep moon_zzz
ic_sleep_off moon_zzz_fill
ic_star bookmark_fill
ic_star_border bookmark
ic_storage tray_full
ic_stream play_fill
ic_subscriptions square_stack_fill
ic_subscriptions_black square_stack_fill
ic_supervisor_account person_2_fill
ic_tag tag
ic_videocam play_rectangle_fill
ic_web globe
transcript text_quote
dots_vertical ellipsis
ic_pear_account person_crop_circle
ic_pear_back chevron_left
ic_pear_chevron:14 chevron_right
ic_pear_chevron_down:16 chevron_down
ic_pear_more ellipsis
ic_pear_more_circle ellipsis_circle
ic_pear_new square_grid_2x2_fill
ic_pear_library square_stack_fill
ic_pear_search search
ic_pear_home house_fill
ic_pear_shows square_stack
ic_pear_saved bookmark
ic_pear_clock clock
ic_pear_downloaded arrow_down_circle
ic_pear_queue list_bullet
ic_pear_list list_dash
ic_pear_latest sparkles
ic_pear_clear xmark_circle_fill
"""
KEEP = {'ic_filter_white': '#ffffff'}
bad = 0
for ln in MAP.split('\n'):
    if not ln.strip(): continue
    a, g = ln.split(); n, _, dp = a.partition(':'); dp = dp or '28'
    src, dst = f'{F7}/f7_{g}.xml', f'{OUT}/{n}.xml'
    if not os.path.exists(src): print('MISSING glyph', g); bad += 1; continue
    col = '?attr/action_icon_color'
    if os.path.exists(dst):
        m = re.findall(r'fillColor="([^"]+)"', open(dst).read()); m = [c for c in m if not re.match('#00.{6}$', c)]
        col = m[0] if m else col
    elif not n.startswith('ic_pear'): print('MISSING drawable', n); bad += 1
    s = open(src).read().replace('#FFFFFFFF', col)
    s = re.sub(r'android:(width|height)="24dp"', rf'android:\1="{dp}dp"', s)
    if g in ('chevron_left', 'chevron_right', 'list_bullet'): s = s.replace('<vector ', '<vector android:autoMirrored="true" ', 1)
    open(dst, 'w').write(s)
print('OK' if not bad else bad)
