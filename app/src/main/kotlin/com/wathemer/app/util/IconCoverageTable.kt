// Which of WhatsApp's own drawables each pack key stands in for, by resource name. Generated from the icon inventory; regenerate, do not edit.
package com.wathemer.app.util

object IconCoverageTable {

    /** One row per key chain: the keys to try in order, then `=`, then the drawable names; a chain of one is just the key. */
    private val ROWS: Array<String> = arrayOf(
        "accessibility=ic_accessibility",
        "accounts_center=wds_ic_accounts_center",
        "ad_group=ad_group,ad_group_alpha8",
        "add=add_icon,ic_add,ic_add_small,ic_add_small_2,ic_add_white,ic_add_white_small,ic_add_white_small_2," +
        "meta_brand_design_system_icons_raster_plus_filled_24,plus_rounded,vec_ic_add,vec_ic_add_control_wds_v2," +
        "vec_ic_add_gray,vec_ic_add_white,wa_ic_add",
        "add_circle=ic_add_circle,vec_ic_action_add_account,vec_ic_add_colored,vec_ic_add_person," +
        "vec_ic_add_person_gray,vec_orders_plus,vec_payments_plus,wa_ic_add_circle",
        "add_to_home_screen=wa_ic_add_to_home_screen",
        "add_to_photos=vec_ic_add_pic,wa_ic_add_to_photos",
        "add_to_photos_on=ic_add_to_photos_selected",
        "ai_chat=wds_ic_ai_chat",
        "ai_content_label=wds_ic_content",
        "ai_face=wds_ic_consumer_ai",
        "ai_memory=wds_ic_memory_ai",
        "ai_sparkle=genai_collapsing_icon_wabai_stardust,ic_ai_restyle,ic_ai_signal,ic_maiba_sparkle,ic_vec_bot_magic," +
        "ic_wabai_stardust_message_wds,vec_ai_sparkle,vec_bot_startdust_main_outline_minor_filled,wds_ic_ai," +
        "wds_ic_ai_filled,wds_ic_ai_star",
        "airplane=ic_travel",
        "album=ic_content_hub_album",
        "align_justify=vec_ic_combined_inbox",
        "archive=ic_archive",
        "arrow_circle_up=arrow_circle_up,vec_sticker_info_move_to_top",
        "arrow_down=ic_arrow_downward,wa_ic_arrow_downward",
        "arrow_down_right=arrow_down",
        "arrow_hook_right=vec_prompt_suggestion_small",
        "arrow_right=ic_arrow_forward,ic_arrow_forward_small,ic_arrow_forward_white,ic_fab_next," +
        "meta_brand_design_system_icons_raster_arrow_right_filled_24,vec_ic_arrow_forward,wa_ic_arrow_forward",
        "arrow_up=ic_arrow_upward,ic_arrow_upward_white,vec_ic_social_overscroll_up_arrow",
        "arrow_up_right=arrow_up,ig_reel_player_trending,vec_ic_previous_backups_open_in_new",
        "article=ic_article,ic_article_filled,ic_article_small,ic_c50_doc,ic_list_alt,vec_ic_action_text_align_left," +
        "vec_ic_article",
        "assignment=ic_assignment,wa_ic_assignment",
        "at_sign=ic_alternate_email,ic_alternate_email_small,ic_alternate_email_small_alpha8,ic_username," +
        "ic_username_at,vec_ic_at,vec_ic_at_symbol,vec_ic_mention",
        "at_sign_on=ic_mention_selected",
        "atom=dot_two_loops_intersected_filled_24,ic_atom_pq,ic_automation_filled",
        "attach=ic_attach_file,ic_attach_file_alpha8",
        "audio_wave=ic_sticker_sound,vec_ic_action_voicechat,vec_ic_graphic_eq,vec_ic_graphic_eq_white," +
        "vec_ic_link_speaker,vec_ic_voicechat,vertical_lines",
        "avatar=ic_settings_unfilled_avatar",
        "back=abc_ic_ab_back_material,ic_arrow_back,ic_arrow_back_alpha8,ic_arrow_back_white," +
        "ic_arrow_back_white_alpha8,ic_arrow_back_white_rtl,ic_back_shadow,ic_cam_back," +
        "meta_brand_design_system_icons_raster_arrow_left_filled_24,wa4a_install_back,wa_ic_arrow_back",
        "background_replace=vec_ic_background_replace_filled,vec_ic_imagine_background",
        "backspace=cl18_ic_action_backspace,ic_action_dialer_clear,ic_backspace,ic_backspace_gray",
        "bank=ic_account_balance,ic_account_balance_small,ic_account_balance_white,vec_ic_upr_bank," +
        "vec_ic_upr_bank_fallback,wa_ic_account_balance",
        "banknote=ic_billing_hub,ic_payments,ic_payments_large,vec_ic_payments,wds_ic_payments",
        "bar_chart=vec_ic_bar_chart",
        "barcode=boleto,ic_boleto",
        "beach_umbrella=ic_beach_access",
        "bell=ic_bell,ic_notifications,ic_notifications_white,permission_notifications,vec_ic_reminder_set_icon," +
        "vec_ic_unmute_list,wa_ic_notifications_1",
        "bell_clock=vec_ic_reminder_create,wds_bell_clock_reminder",
        "bell_clock_off=vec_ic_reminder_cancel,wds_bell_clock_reminder_slash",
        "bells_stacked=meta_brand_design_system_icons_raster_bells_stacked_outline_24",
        "birthday_cake=vec_ic_birthday_cake,vec_ic_business_contact_manager_cake,vec_ic_cake," +
        "vec_ic_contact_manager_cake",
        "block=ic_block,ic_block_alpha8,ic_block_small,wa_ic_block",
        "bluetooth=ic_bluetooth,wa_ic_bluetooth",
        "blur=wds_ic_blur_on",
        "boat=ic_directions_boat",
        "bolt=attachment_quick_reply,ic_quick_reply_action,instant_chat_bolt_icon,wa_ic_bolt",
        "bolt_circle=vec_bolt",
        "bolt_on=flash_on,ic_flash_on",
        "book_open=wa_ic_contact_manager,wa_ic_menu_book",
        "bookmark=ic_bookmark,ic_bookmark_small,ic_ig_save_pano,keep,message_keep_media_gallery,message_keep_teal_anim",
        "bookmark_off=ic_action_undo_keep,ic_bookmark_slash",
        "briefcase=ic_business_center,ic_business_center_wds",
        "brightness=ic_brightness_6",
        "brightness_high=ic_brightness_5",
        "brightness_low=ic_brightness_7",
        "broadcast=wds_ic_broadcast_message,wds_ic_broadcast_message_alpha8",
        "broadcast_on=wds_ic_broadcast_message_filled",
        "brush=ic_sticker_restore",
        "brush_ai=vec_ic_chat_theme_use_ai,wds_brush_ai,wds_ic_brush_imagine_ai_filled",
        "bug=wa_ic_bug_report,wa_ic_bug_report_alpha8",
        "building=ic_domain",
        "bundle_chats=vec_ic_bundle_groups_btn",
        "calendar=ic_calendar_month,ic_calendar_month_alpha8,material_ic_calendar_black_24dp,vec_ic_calendar_month," +
        "wa_ic_calendar_month",
        "calendar_add=vec_ic_calendar_add_on",
        "calendar_search=ic_search_by_date",
        "call=ic_action_audio_call,ic_action_dialer_call,ic_btn_call_audio,ic_call,ic_call_large_2,ic_call_white," +
        "ic_call_white_alpha8,mpw_ic_phone,vec_ic_phone_receiver,wa_ic_call,wa_ic_call_filled",
        "call_add=ic_add_call,ic_add_call_filled,ic_add_call_filled_alpha8",
        "call_dropdown=ic_unified_phone_icon,vec_ic_unified_phone_icon",
        "call_end=ic_action_end_call_filled,ic_call_end",
        "call_incoming=call_log_bubble_voice_call_incoming_filled_wds",
        "call_link=ic_attachment_call_link",
        "call_log=ic_call_log",
        "call_made=vec_ic_call_made",
        "call_missed=ic_call_missed,ic_phone_missed_red_small,ic_phone_missed_small,phone_missed_24,vec_ic_call_missed",
        "call_outgoing=call_log_bubble_voice_call_outgoing,call_log_bubble_voice_call_outgoing_filled_wds",
        "call_received=ic_call_received,vec_ic_call_received",
        "camera=camera_entry_point_input_camera_white,frame_overlay_gallery_camera,ic_attachment_camera," +
        "ic_photo_camera,ic_photo_camera_alpha8,ic_photo_camera_filled,ic_photo_camera_large,ic_photo_camera_white," +
        "ic_photo_camera_white_alpha8,ic_photo_camera_white_large,icon_camera,vec_ic_photo_camera",
        "camera_add=vec_ic_fab_camera_plus,wa_ic_add_a_photo",
        "camera_dual=ic_camera_dual",
        "camera_flip=ic_camera_flip,ic_flip_camera_android,ic_voip_switch_camera_control_filled",
        "camera_reply=ic_camera_reply_filled_wds,vec_ic_camera_reply",
        "camera_stack=vec_camera_stack",
        "cancel_circle=hatch_activity_step_failed,ic_cancel,ic_cancel_filled,ic_mtrl_chip_close_circle," +
        "ic_quiz_wrong_option,mtrl_ic_cancel,vec_ic_cancel,vec_ic_cancel_disabled,vec_ic_cancel_enabled," +
        "vec_ic_highlight_off",
        "captions_off=vec_ic_closed_caption_disabled",
        "car=ic_directions_car,ic_directions_car_white",
        "caret_down=age_collection_arrow_down,ic_arrow_drop_down,material_ic_menu_arrow_down_black_24dp," +
        "mtrl_ic_arrow_drop_down,vec_ic_arrow_drop_down",
        "caret_right=abc_ic_arrow_drop_right_black_24dp,ic_arrow_right,wa_ic_arrow_right",
        "caret_up=mtrl_ic_arrow_drop_up",
        "carousel=ic_carousel,meta_saves_ic_carousel_filled_24",
        "cart_add=ic_add_shopping_cart",
        "catalog=ic_catalog",
        "category=ic_category,ic_category_white",
        "celebration=wds_ic_celebration_filled",
        "cell_tower=ic_silent_auth",
        "channel_add=vec_ic_create_newsletter_wds",
        "channels=vec_ic_channels,vec_ic_newsletter,vec_ic_newsletter_sysmsg,vec_wds_ic_channels_filled,wds_ic_channels",
        "chat_double=chats_double,ic_chats_double,vec_ic_forum",
        "chat_help=ic_chat_support,vec_ic_chat_support_wds",
        "chat_lock=ic_auth_interstitial_cl_icon,ic_chat_lock,ic_chat_lock_outline,wa_ic_chatlock_outline," +
        "wds_ic_encrypted_chat",
        "chat_unlock=ic_chat_unlock_outline",
        "check=about_ic_done,action_profile_photo_editor_done,backup_info_card_line_tick,ic_check,ic_check_colored," +
        "ic_check_large,ic_check_large_2,ic_check_small,ic_check_theme_aware,ic_check_white,ic_check_white_small," +
        "ic_password_check_unchecked,ic_tick_ok,selected_icon,vec_ic_done,vec_wds_switch_thumb_check,wa_ic_check," +
        "wa_lead_gen_ic_check,wds_list_item_checkbox_tick",
        "check_box=ic_select_check_box",
        "check_circle=biz_tab_notification_icon_success,checkmark_circle,cl18_ic_action_submit,clabe_input_icon_valid," +
        "hatch_ic_consent_account_unselected,ic_check_circle,ic_check_circle_filled,ic_check_circle_large," +
        "ic_check_circle_large3,ic_check_circle_large_2,ic_check_circle_small,ic_check_circle_white," +
        "ic_filled_checkmark,ic_mtrl_chip_checked_circle,ic_quiz_correct_not_voted," +
        "meta_brand_design_system_icons_raster_checkmark_circle_filled_24,wa_ic_check_circle,wds_ill_circle_check",
        "check_circle_dashed=ic_complete_profile_task,ic_ghost_badge_16,ic_ghost_badge_20",
        "check_circle_multi=ic_round_check_multi_selection_poll_type",
        "check_circle_on=hatch_ic_consent_account_selected,ic_round_check_selected,ic_round_check_selected_image," +
        "vec_check_circle,vec_ic_check_circle_filled,wa_ic_check_circle_filled",
        "check_on=ic_password_check_checked",
        "check_square=ic_hatch_goals",
        "checkbox=ic_check_box_outline_blank",
        "checkbox_indeterminate=ic_indeterminate_check_box",
        "checkbox_on=ic_check_box",
        "checklist=ic_checklist",
        "chevron_circle_double_right=vec_ic_datasharing_biz_ai_v2",
        "chevron_circle_down=vec_ic_expand_circle_down",
        "chevron_circle_right=vec_ic_datasharing_v2,vec_ic_expand_circle_right",
        "chevron_down=button_down,ic_arrow_down_24dp,ic_expand_more,ic_keyboard_arrow_down," +
        "ic_keyboard_arrow_down_large,ic_media_tool_expand,ic_transcription_expand_icon," +
        "meta_brand_design_system_icons_raster_caret_down_outline_16,vec_ic_expand_more,vec_ic_keyboard_arrow_down," +
        "wa4a_install_chevron_down",
        "chevron_left=ic_arrow_back_ios_new,ic_chevron_left,material_ic_keyboard_arrow_left_black_24dp," +
        "meta_brand_design_system_icons_raster_caret_left_filled_16," +
        "meta_brand_design_system_icons_raster_caret_left_outline_24,vec_ic_arrow_back_ios_new,wa_ic_chevron_left",
        "chevron_right=abc_ic_go_search_api_material,chevron,chevron_right,chevron_right_alpha8," +
        "group_info_chevron_right,ic_arrow_forward_ios,ic_chevron_right,ic_chevron_right_small,ic_right_arrow," +
        "material_ic_keyboard_arrow_right_black_24dp,meta_brand_design_system_icons_raster_caret_right_filled_16," +
        "meta_brand_design_system_icons_raster_caret_right_outline_16,vec_chevron_right,vec_ic_arrow_forward_ios," +
        "vec_ic_hatch_chevron_right,vec_right_chevron,wa_ic_chevron_right",
        "chevron_up=button_up,ic_caret_up,ic_keyboard_arrow_up,ic_keyboard_arrow_up_alpha8,ic_keyboard_arrow_up_small," +
        "ic_keyboard_arrow_up_white,vec_ic_expand_less,vec_ic_keyboard_arrow_up,wa_ic_chevron_up",
        "circle_dot=vec_ic_radio_button_checked",
        "circle_outline=ic_radio_button_unchecked,ic_round_check_default," +
        "meta_brand_design_system_icons_raster_circle_outline_24,vec_circle_outline,vec_hollow_circle",
        "circle_outline_on=meta_brand_design_system_icons_raster_circle_circle_outline_24",
        "clear=abc_ic_clear_material,vec_ic_search_clear_16dp",
        "clock=ic_clock_black_24dp,ic_marketing_message_small_processing_icon,ic_schedule,ic_schedule_small," +
        "ic_schedule_small_2,ic_schedule_small_3,ic_schedule_white,pending,quick_reply_picker_hours_ui_refresh," +
        "vec_ic_clock_nine,vec_ic_poll_end_time,wa_ic_schedule",
        "clock_on=wa_ic_schedule_filled",
        "clock_sparkle=wds_ic_meta_ai_tasks",
        "close=company_layer_icons_close_outline_24,ic_cam_close,ic_close,ic_close_button,ic_close_camera," +
        "ic_close_large,ic_close_large_2,ic_close_large_3,ic_close_small,ic_close_small_3,ic_close_small_4," +
        "ic_close_themed,ic_close_white,ic_close_white_alpha8,ic_close_white_large,ic_close_white_small," +
        "ic_close_white_small_2,ic_viewonce_cancel,ic_xmds_close,material_ic_clear_black_24dp," +
        "meta_brand_design_system_icons_raster_x_filled_24,meta_brand_design_system_icons_raster_x_outline_24," +
        "vec_ic_bottom_sheet_close,vec_ic_close,vec_ic_close_large,vec_ic_close_white,wa4a_install_close,wds_ic_close," +
        "xmds_close",
        "closed_caption=vec_ic_closed_caption",
        "cloud=ic_settings_cloud_storage",
        "cloud_download=ic_cloud_download,ic_cloud_download_white,ic_cloud_download_white_small",
        "cloud_off=vec_ic_cloud_off",
        "cloud_upload=ic_backup,ic_backup_white,ic_settings_chat_backup,vec_ic_cloud_upload," +
        "wa_archive_overflow_ic_backup,wds_ic_business_platform",
        "code=bot_rich_response_code_icon",
        "collection=ic_create_collection",
        "colorize=ic_colorize",
        "comedy_mask=vec_ic_comedy_mask",
        "comma=ic_key_comma",
        "community=ic_community_alpha8,ic_community_people_icon_wds,ic_community_wds_alpha8,msg_status_invite," +
        "msg_status_invite_filled_wds,vec_avatar_community_colorable,vec_ic_communities_placeholder,vec_ic_community," +
        "vec_ic_community_wds",
        "community_add=fab_community_add_filled",
        "community_on=vec_ic_community_filled_wds",
        "compass=ic_explore,ic_upi_international_icon,meta_ai_map_compass",
        "compose=aura_benefit_detail_new_chat,ic_edit_square,ic_new_chat,ic_new_chat_filled,ic_new_chat_filled_alpha8," +
        "vec_ic_chat_add,vec_ic_new_chat,wa_ic_square_and_pencil",
        "connections=ic_connections",
        "contacts=ic_contacts,ic_contacts_large,ic_contacts_small,ic_contacts_small_alpha8,ic_contacts_white_large," +
        "vec_ic_recent_actors_filled,wa_ic_contacts",
        "copy=abc_ic_menu_copy_mtrl_am_alpha,ic_content_copy,pix_copy_icon_filled",
        "countdown_timer=ic_sticker_sound_countdown",
        "coupon=wa_ic_coupon",
        "credit_card=autofill_card_icon_generic,ic_credit_card,ic_credit_card_alpha8,ic_credit_card_small," +
        "ic_credit_card_white,ic_hatch_shopify_card,wa_ic_credit_card",
        "credit_card_add=ic_add_card",
        "credit_card_error=card_error_info",
        "crop_16_9=crop_16_9",
        "crop_9_16=crop_9_16",
        "crop_rotate=ic_cam_crop_rotate,ic_crop_rotate",
        "crop_shape_circle=crop_circle",
        "crop_shape_heart=crop_heart",
        "crop_shape_square=crop_square",
        "crop_shape_star=crop_star",
        "currency_aed=vec_ic_upr_currency_aed_filled,vec_ic_upr_currency_aed_outline",
        "currency_egp=vec_ic_upr_currency_egp_filled,vec_ic_upr_currency_egp_outline",
        "currency_hkd=vec_ic_upr_currency_hkd_filled,vec_ic_upr_currency_hkd_outline",
        "currency_idr=vec_ic_upr_currency_idr_filled,vec_ic_upr_currency_idr_outline",
        "currency_real=ic_currency_real,wds_ic_currency_real",
        "currency_try=vec_ic_upr_currency_try_filled,vec_ic_upr_currency_try_outline",
        "currency_twd=vec_ic_upr_currency_twd_filled,vec_ic_upr_currency_twd_outline",
        "current_location=btn_send_current_location",
        "custom_list=ic_switch_account,vec_ic_add_to_photos,vec_ic_lists_qp_banner,vec_list_icon",
        "cut=abc_ic_menu_cut_mtrl_alpha,ic_trim",
        "cutout=ic_cutout_off",
        "cutout_on=ic_cutout_on",
        "dangerous=vec_ic_dangerous",
        "dashboard=ic_partner_dashboard",
        "data_sharing=vec_ic_datasharing",
        "data_usage=ic_data_usage,vec_ic_data_saver,vec_ic_data_usage,wa_archive_overflow_ic_data_usage",
        "delete=ic_cam_delete,ic_delete,ic_delete_red,ic_delete_white,ic_orion_delete_contact,remove_icon," +
        "vec_ic_delete,vec_ic_trash,vec_sticker_info_remove,wa_ic_delete",
        "delete_sweep=vec_ic_delete_sweep",
        "delivery_truck=ic_hatch_shopify_delivery,ic_truck_shipping,mpw_ic_address,vec_ic_local_shipping",
        "deselect_all=ic_playlist_remove",
        "devices=ic_devices,ic_devices_2,ic_devices_2_alpha8,vec_ic_android_devices_link," +
        "vec_ic_linked_device_indicator,wa_ic_devices",
        "dialpad=ic_action_dialer_fab,ic_dialpad,ic_dialpad_gray,ic_dialpad_small",
        "diamond=ic_diamond,vec_ic_diamond,vec_ic_diamond_filled",
        "dictation=vec_ic_live_dictation",
        "digits=ic_pin,vec_ic_pin",
        "disappearing_timer=ephemeral_timer,ic_av_timer,ic_chatlist_ephemeral,ic_ephemeral,ic_ephemeral_v2," +
        "ic_group_ephemeral,ic_group_ephemeral_v2,ic_group_ephemeral_v2_alpha8,ic_group_ephemeral_v3",
        "document=ic_action_transcribe,ic_attachment_document_v2,ic_description,ic_description_large,ic_draft," +
        "ic_draft_ad_solid,ic_marketing_message_small_draft_icon,ic_text_document,ic_wamo_lead_form," +
        "msg_status_flows_response_sent_v2,vec_ic_description,vec_ic_description_gray," +
        "wds_vec_ic_settings_account_unfilled_description",
        "document_add=ic_overflow_notes",
        "document_audio=ic_attachment_document_audio",
        "document_scanner=ic_document_scanner",
        "dollar=ic_connections_payment_dollar",
        "doodle_pattern=ic_wds_doodle_pattern",
        "doodle_pattern_off=ic_wds_doodle_pattern_slash",
        "dot=ic_key_decimal,ic_progress_grey,meta_brand_design_system_icons_raster_dot_outline_24",
        "double_check=ic_notif_mark_read,ic_read,ic_read_alpha8,msg_status_client,msg_status_client_alpha8,vec_ic_read," +
        "vec_wds_ic_read",
        "double_chevron_down=ic_keyboard_double_arrow_down",
        "download=ic_download,ic_download_large,ic_download_small,ic_download_white_small,ic_download_white_small_2," +
        "ic_viewonce_download,vec_ic_download,wds_ic_download",
        "download_circle=inline_gif_download",
        "download_done=vec_ic_downloaded",
        "drag_handle=ic_drag_handle,reorder_handle,vec_ic_drag_handle,vec_ic_menu_reorder",
        "dumbbell=ic_fitness_center",
        "edit=cl18_ic_edit_icon,ic_cam_draw,ic_edit,ic_edit_2,ic_edit_filled,ic_edit_small,ic_edit_white," +
        "material_ic_edit_black_24dp,menu_favorites_edit,vec_ic_imagine_describe,vec_ic_pencil_edit,wa_ic_edit," +
        "wds_ic_edit_outline",
        "edit_circle=vec_ic_edit_alt",
        "edit_lines=vec_ic_stickers_expression",
        "edit_note=ic_checkbook",
        "email=mpw_ic_email",
        "emoji=ic_cam_sticker,ic_insert_emoticon,ic_mood,ic_mood_alpha8,ic_mood_black,ic_mood_colored,ic_mood_filled," +
        "ic_mood_white,vec_chat_setting_emoji,vec_ic_mood",
        "emoji_sparkle=vec_meta_ai_imagine_me_icon,wds_ic_imagine_me_ai_face",
        "emoji_sticker=ic_sticker,ic_sticker_normal,ic_sticker_outlined,ic_sticker_outlined_white,sticker_empty_wds," +
        "vec_chat_setting_sticker,vec_ic_sticker,vec_ic_stickers_magic,vec_sticker_info_create_your_own,wds_ic_sticker",
        "emoji_sticker_on=sticker_empty_focus_wds",
        "emoji_sticker|emoji=ic_sticker_smiley,ic_sticker_smiley_alpha8",
        "eraser=ic_sticker_eraser",
        "error=fingerprint_dialog_error,ic_error,ic_error_red,ic_error_red_small,ic_error_small," +
        "ic_marketing_message_small_send_error_icon,mtrl_ic_error,vec_negative,wa_ic_error,wa_ic_error_filled",
        "event=ic_attachment_event",
        "exclamation=ic_exclamation,integrity_scam_badge_glyph,item_error",
        "exit=ic_exit_group,ic_logout",
        "expand_all=vec_ic_imagine_expand,vec_ic_zoom_out_map",
        "explicit_badge=vec_ic_explicit",
        "eye=cl18_ic_visibility_blue_24px,cl18_ic_visibility_on,ic_premium_message_preview,ic_views,ic_visibility," +
        "meta_brand_design_system_icons_raster_eye_outline_24,vec_ic_visibility_on,vec_ic_visibility_wds",
        "eye_off=cl18_ic_visibility_off_blue_24px,ic_format_spoiler,ic_status_receipts_disabled_shadow," +
        "ic_visibility_off,meta_brand_design_system_icons_raster_eye_off_outline_24,vec_ic_poll_votes_hidden," +
        "vec_ic_visibility_off",
        "face_laughing=expressions_tray_v4_mood_haha",
        "face_sad=expressions_tray_v4_mood_sad",
        "face_surprised=expressions_tray_v4_mood_wow",
        "fast_forward=wds_ic_fast_forward_filled",
        "fastfood=ic_fastfood",
        "filter=org_members_filter,vec_ic_filter,vec_ic_filter_icon",
        "filter_list=ic_filter_list",
        "filter_on=org_members_filter_selected,vec_ic_filter_icon_selected",
        "fingerprint=fingerprint_dialog_fp_icon,ic_fingerprint,settings_fingerprint_icon",
        "flag=ic_emoji_flags,ic_flag,ic_flag_white,meta_brand_design_system_icons_raster_flag_outline_24,vec_ic_flag",
        "flash_auto=flash_auto,ic_flash_auto",
        "flash_off=flash_off,ic_flash_off",
        "flask=ic_science,wa_ic_science",
        "flower=ic_ai_tab_create_card",
        "folder=frame_overlay_gallery_folder,ic_folder,ic_folder_large,ic_google_native_picker,ic_sticker_sound_file," +
        "ic_unread_folders",
        "folder_move=vec_ic_folder_move",
        "folder_shared=vec_ic_folder_shared",
        "food_beverage=ic_emoji_food_beverage,wa_ic_emoji_food_beverage",
        "format_bold=ic_format_bold,ic_vec_format_bold",
        "format_italic=ic_format_italic,ic_vec_format_italic",
        "format_strikethrough=ic_format_strikethrough,ic_vec_format_strikethrough",
        "forward=ic_ads_share,ic_forward,ic_forward_small,ic_forward_white,ic_media_forward",
        "forward_10s=fast_forward_10",
        "fullscreen=ic_cold_start_fullscreen,ic_fullscreen,ic_fullscreen_white,ic_pip_expand",
        "fullscreen_exit=ic_cold_start_fullscreen_exit,ic_fullscreen_exit,ic_fullscreen_exit_white,ic_pip_collapse",
        "fx_bulge=instant_filter_bulge",
        "fx_chromatic=instant_filter_chromatic",
        "fx_cool_fade=instant_filter_cool_fade",
        "fx_cool_grain=instant_filter_cool_grain",
        "fx_dream=instant_filter_dream",
        "fx_dual=instant_filter_dual",
        "fx_fade=instant_filter_fade",
        "fx_fisheye=instant_filter_fisheye",
        "fx_flip=instant_filter_flip",
        "fx_glitch=instant_filter_glitch",
        "fx_goof=instant_filter_goof",
        "fx_grain=instant_filter_grain",
        "fx_kaleidoscope=instant_filter_kaleidoscope",
        "fx_mirror=instant_filter_mirror",
        "fx_nervous=instant_filter_nervous",
        "fx_original=instant_filter_original",
        "fx_pixel=instant_filter_pixel",
        "fx_prism=instant_filter_prism",
        "fx_retro=instant_filter_retro",
        "fx_soft_blur=instant_filter_soft_blur",
        "fx_soft_pixel=instant_filter_soft_pixel",
        "fx_tears=instant_filter_tears",
        "fx_tunnel=instant_filter_tunnel",
        "fx_vhs=instant_filter_vhs",
        "game_controller=meta_brand_design_system_icons_raster_game_controller_outline_24",
        "gavel=ic_bb_pro_max_bid,ic_gavel",
        "gif=expressions_tray_v4_gif,ic_gif_normal,ic_gif_thumb,mark_gif,msg_status_gif,msg_status_gif_filled_wds," +
        "vec_chat_setting_gif,vec_ic_gif",
        "gif_edit=vec_ic_gif_edit",
        "gift=ic_coupon,ic_gift_icon,ic_gift_reward,ic_light_gift,ic_redeem,wa_ic_redeem,wds_ic_gift",
        "glasses=meta_brand_design_system_icons_raster_smart_glasses_outline_72,vec_ic_glasses,vec_ic_smartglasses",
        "globe=ic_language,ic_public,ic_public_large,vec_ic_language,vec_ic_public",
        "globe_search=vec_ic_search_globe,vec_ic_search_google_icon",
        "grid=four_squares_grid,hatch_approval_default_icon,ic_grid_normal,ic_grid_view,ic_grid_view_alpha8," +
        "ic_hatch_connectors,vec_sticker_info_view_pack",
        "grid_add=expressions_tray_v4_organize",
        "grid_lines=ic_grid_on,ic_grid_on_white",
        "group=avatar_group_colorable,avatar_group_colorable_alpha8,avatar_group_colorable_large,ic_group," +
        "ic_group_large,ic_group_small,meta_brand_design_system_icons_raster_two_people_outline_24,vec_ic_group," +
        "vec_ic_group_2,vec_ic_group_wds,vec_ic_group_wds_filled,wa_ic_group_filled",
        "group_add=ic_action_new_group,ic_group_add,ic_group_add_alpha8,ic_group_add_filled,ic_group_add_large",
        "group_circles=meta_brand_design_system_icons_raster_two_people_circles_outline_24",
        "group_pending=vec_ic_pending_groups",
        "groups=ic_groups",
        "hamburger=hatch_ic_menu",
        "hand_heart=ic_volunteer_activism,vec_ic_volunteer_activism,wa_ic_volunteer_activism",
        "hand_raised=ic_back_hand,ic_hand_raised,vec_raise_hand_icon",
        "hand_raised_off=vec_lower_hand_icon",
        "hand_stop=ic_front_hand",
        "handyman=ic_handyman",
        "hanger=ic_checkroom",
        "hash=ic_hash_number,vec_ic_tag",
        "hd=ic_hd_label,ic_media_quality_standard,ic_quality_hd_off,wds_ic_hd_filled",
        "hd_check=wds_ic_hd_check",
        "hd_failed=ic_quality_hd_failed",
        "hd_label=ic_hd_video_label",
        "hd_on=ic_media_quality_hd,ic_quality_hd_filled",
        "headphones=headphone_played,ic_attachment_audio,ic_headphones,ic_headphones_filled,ic_headphones_large," +
        "ic_headphones_large_2,ic_headphones_large_3,ic_headphones_white",
        "headset=vec_ic_headset",
        "heart=call_log_add_favorite,expressions_tray_v4_mood_love,ic_ig_heart_pano,vec_ic_favourite,wa_ic_favorite," +
        "wds_ic_favorite_filled",
        "heart_off=vec_ic_favorite_off",
        "heart_on=vec_ic_favourite_filled",
        "heart_pulse=meta_ai_health_provider_generic",
        "help_circle=ic_help,ic_questions_create_icon,meta_brand_design_system_icons_raster_question_circle_outline_24," +
        "wa_ic_help,wa_ic_help_filled,wds_ic_help_filled",
        "history=ic_history,ic_history_large,view_history_icon,wa_ic_history",
        "history_error=ic_chats_backup_error,ic_restore_error",
        "hologram=wds_ic_hologram_filled",
        "home_work=ic_home_work",
        "hospital=ic_local_hospital",
        "hotel=ic_hotel",
        "hourglass=ic_hourglass,ic_load_upi_number",
        "id_card=ic_newsmode_checkout,vec_ic_id_card",
        "image=acpv2_media_icon,ic_carousel_facebook,ic_image,ic_image_white,ic_media_picker,ic_photo,ic_photo_large," +
        "ic_photo_white,meta_saves_ic_photo_square_filled_24,vec_use_a_photo,wa_ic_image,wa_ic_image_filled",
        "image_add=ic_add_photo_alternate,vec_ic_add_photo",
        "image_ai=ic_ai_tab_create_image,ic_photo_ai,vec_ic_ai_image,vec_ic_ai_imagine,wds_ic_photo_ai,wds_photo_ai," +
        "wds_photo_ai_filled",
        "image_broken=ic_broken_image,ic_broken_image_white,ic_missing_thumbnail_media," +
        "ic_missing_thumbnail_media_camera,ic_missing_thumbnail_media_small",
        "image_frame=ic_bitmap",
        "image_remove=ic_clear_media",
        "inbox=vec_ic_inbox,vec_ic_unified_inbox",
        "inbox_separated=vec_ic_separated_inbox",
        "info_circle=ic_ephemeral_info_knockout,ic_info_2,ic_info_icon,ic_info_small,ic_info_white," +
        "ic_new_provider_info,ic_transcription_info_icon,meta_brand_design_system_icons_raster_i_circle_outline_24," +
        "vec_ic_info_16dp,vec_ic_info_filled,wa_ic_info,wamo_vec_ic_info_filled",
        "info_i=ic_info_i",
        "key=hatch_cvm_pin_ic_key,ic_key,ic_key_large,vec_ic_key,vec_ic_settings_filled_key_wds",
        "keyboard=hatch_browser_keyboard,ic_keyboard,ic_keyboard_black_24dp",
        "label=ic_label,ic_label_filled,ic_label_white,vec_ic_label_white,wa_ic_label",
        "label_off=ic_label_off,vec_ic_label_off,vec_ic_label_off_grey",
        "laptop=ic_hatch_browser_tasks,vec_ic_calls_web_activation_computer",
        "layout_grid_2x2=layouts_grid_2_by_2",
        "layout_grid_2x3=layouts_grid_2_by_3",
        "layout_horizontal=wds_ic_horizontal_layout",
        "layout_one_over_two=layouts_grid_1_and_2",
        "layout_three_stacked=layouts_grid_1_by_3",
        "layout_two_one_two=layouts_grid_2_1_2",
        "layout_two_stacked=layouts_grid_1_by_2",
        "layout_vertical=wds_ic_vertical_layout",
        "layouts=layouts_icon",
        "leaderboard=vec_ic_leaderboard",
        "light_mode=ic_light_mode",
        "lightbulb=biz_tab_notification_icon_info,hatch_ideas_default_icon,ic_emoji_objects,ic_icon_bulb,ic_lightbulb," +
        "vec_ic_lightbulb,vec_ic_lightbulb_filled,vec_ic_lightbulb_gray,wa_ic_lightbulb",
        "lightbulb_sparkle=meta_ai_reasoning,vec_ic_lightbulb_sparkle",
        "line_chart=ic_show_chart",
        "link=ic_link,ic_link_small,ic_link_white,ic_vec_format_link,vec_ic_link_placeholder,wa_ic_link",
        "link_off=wa_ic_link_off",
        "list_bullets=ic_browse_documents,ic_format_list_bulleted,ic_format_menu_list_bulleted,ic_list," +
        "ic_vec_format_list_bulleted,wa_ic_format_list_bulleted",
        "list_check=ic_hatch_activity",
        "list_numbered=ic_format_menu_list_numbered,ic_vec_format_list_numbered",
        "live_location=ic_info_live_location,ic_inline_live_location,ic_inline_live_location_filled_wds," +
        "ic_live_location,ic_quoted_live_location,ic_request_location,vec_ic_live_location_sharing," +
        "vec_ic_share_live_location",
        "live_wallpaper=vec_ic_live_wallpaper_badge",
        "location_person=vec_ic_request_live_location",
        "location_pin=ic_business_search_location,ic_location_on,ic_location_on_filled,ic_location_on_filled_small," +
        "ic_location_on_filled_small_2,ic_location_on_large,ic_location_on_small,ic_location_on_white," +
        "location_pin_outline,vec_ic_contextual_location,vec_ic_location_on,vec_ic_location_on_filled," +
        "vec_ic_location_pin",
        "location_pin_star=wds_business_directory_location",
        "login=meta_brand_design_system_icons_raster_arrow_right_shallow_u_outline_24",
        "low_light_off=ic_camera_low_light_manually_disabled,ic_camera_low_light_system_disabled",
        "magic_wand=vec_ic_wand",
        "mail=ic_hatch_shopify_mail,ic_mail,universal_reach_banner_envelope,vec_email_unfilled,vec_ic_contextual_mail",
        "mail_open=ic_drafts",
        "mail_send=high_intent_banner_envelope,ic_banner_marketing_message,ic_premium_message_empty_media_24," +
        "ic_premium_message_empty_media_30,vec_ic_envelope_send_empty_24",
        "map=meta_brand_design_system_icons_vector_three_panels_outline_24",
        "mark_chat_unread=ic_unreadchats",
        "media_folder=ic_perm_media,ic_perm_media_alpha8,vec_ic_google_native_picker,vec_ic_perm_media",
        "media_quality=ic_media_quality,vec_wds_ic_hd_settings",
        "megaphone=broadcast_status_icon,broadcast_status_icon_onmedia,ic_announcement,ic_campaign,ic_campaign_alpha8," +
        "ic_campaign_filled,ic_campaign_small,ic_campaign_white,ic_campaign_white_small,vec_ic_campaign," +
        "wa_ic_campaign_megaphone",
        "megaphone_off=ic_megaphone_slash_filled,ic_megaphone_slash_mute_unfilled,vec_ic_announcement_group_closed",
        "menu=abc_ic_menu_overflow_material,wa_ic_more_vert",
        "menu_open=ic_menu_open",
        "message=ic_action_compose,ic_action_dialer_chat,ic_ads_comment,ic_ig_comment_pano,ic_settings_chats," +
        "ic_wamo_cta_chat,insights_chat_icon,status_ad_chat_icon,vec_ic_ad_attribution,vec_ic_chat,vec_ic_chat_filled," +
        "vec_ic_chat_filled_large,vec_sticker_info_show_in_chat,wa_ic_message,wds_ic_chat,wds_vec_ic_chat_outline",
        "message_unsupported=ic_unsupported,msg_status_unsupported_normal,msg_status_unsupported_normal_filled_wds," +
        "vec_ic_unsupported_message,vec_ic_unsupported_message_filled",
        "message_waiting=msg_status_gray_msg_waiting_filled_wds,permission_sms",
        "mic=aura_benefit_detail_mic,ic_keyboard_voice,ic_mic,ic_mic_filled,ic_mic_filled_alpha8,ic_mic_large," +
        "ic_mic_large_filled,ic_mic_large_filled_alpha8,ic_mic_red,ic_mic_red_large,ic_mic_small_filled," +
        "ic_mic_white_large,ic_mic_white_large_2,ic_mic_white_large_3,mic_played,sticker_sound_mic," +
        "vec_ic_keyboard_voice_filled,vec_ic_lwc_mic_on,vec_ic_ptt_mic",
        "minimize=vec_ic_calling_header_minimize,vec_ic_calling_header_minimize_large",
        "minus=vec_ic_remove,vec_ic_remove_control_wds_v2,vec_wds_switch_thumb_minus",
        "money_off=ic_money_off",
        "moon=ic_dark_mode",
        "moon_on=ic_camera_low_light_on",
        "more_horizontal|menu=ic_media_tool_overflow,ic_more_horiz,ic_more_horiz_small," +
        "meta_brand_design_system_icons_raster_three_dots_horizontal_filled_24," +
        "meta_brand_design_system_icons_raster_three_dots_horizontal_outline_16," +
        "meta_brand_design_system_icons_raster_three_dots_horizontal_outline_24,wa_ic_more_horiz",
        "motion_photo=ic_motion_photo_disabled,ic_motion_photos_toggle_nux,ic_motion_photos_toggle_off",
        "motion_photo_error=ic_motion_photo_error",
        "motion_photo_on=ic_motion_photo_enabled,ic_motion_photos_toggle_on",
        "motion_photo_pause=ic_motion_photo_pause",
        "motorcycle=ic_two_wheeler",
        "music_note=ic_music_note,ig_reel_player_music,vec_ic_music_note_white",
        "music_only=music_shape_music_only_icon",
        "music_shape_cassette=music_shape_cassette_icon",
        "music_shape_lyrics=music_shape_lyrics_icon",
        "music_shape_polaroids=music_shape_custom_polaroids_icon",
        "music_shape_vinyl=music_shape_vinyl_icon",
        "mute=ic_voip_mute_filled,microphone_off,vec_ic_mic_off,vec_ic_voip_video_mute",
        "mute_chat=ic_notifications_off,ic_notifications_off_alpha8,ic_notifications_off_filled," +
        "ic_notifications_off_white,ic_notifications_off_white_alpha8," +
        "meta_brand_design_system_icons_raster_bell_off_filled_16,vec_ic_list_muted,vec_ic_mute_list," +
        "vec_ic_notifications_off",
        "mute_on=ic_voip_mute_filled_red",
        "my_location=ic_location_searching,ic_my_location,ic_my_location_large,ic_my_location_white",
        "my_location_on=ic_my_location_colored",
        "nature=ic_emoji_nature",
        "near_me=ic_near_me",
        "near_me_off=ic_near_me_disabled",
        "newspaper=ic_hatch_feed,ic_news,ic_newsmode",
        "north_west=abc_ic_commit_search_api_mtrl_alpha",
        "notes=ic_notes,quick_reply_text_icon",
        "open_in_full=ic_open_in_full",
        "open_in_new=ic_action_open,ic_link_action,ic_open_in_new,ic_remittance_open_in_new,ic_wamo_open_in_new," +
        "vec_ic_app_switcher_open_in_new,vec_ic_open_in_new",
        "padlock=ic_fbpay_lock_gray,ic_lock,ic_lock_alpha8,ic_lock_large,ic_lock_large_2,ic_lock_small,ic_lock_small_2," +
        "ic_lock_small_3,ic_lock_small_alpha8,ic_lock_small_white,ic_lock_tos,ic_loginback_lock," +
        "ic_voip_e2ee_padlock_flat,ic_wamo_lock_filled,vec_ic_lock,vec_ic_lock_filled,vec_ic_lock_filled_small," +
        "vec_ic_lock_wds_filled,vec_ic_voip_e2ee_padlock_filled,wa_ic_lock",
        "padlock_body=ic_ptt_lock_body",
        "padlock_check=ic_lock_check_filled,wds_ic_lock_circle_checkmark",
        "padlock_person=ic_lock_person,vec_ic_lock_person_list",
        "padlock_shackle=ic_ptt_lock_shackle",
        "padlock_sparkle=ic_lock_meta_ai,ic_private_processing_ai_lock_sparkle," +
        "ic_private_processing_ai_lock_sparkle_fill,ic_settings_private_ai_lock,vec_ic_voip_private_processing_filled," +
        "voice_output_lock",
        "palette=ic_color_tool,ic_palette,ic_sticker_style,wds_ic_paint_palette",
        "parental_controls=ic_pmta_parental_controls,wds_ic_sponsor_controls_filled",
        "party_popper=expressions_tray_v4_mood_yay",
        "passkey=ic_person_badge_key_fill,vec_ic_passkey,vec_ic_passkey_large,wds_ic_passkey",
        "password=ic_password_2,pmta_ic_password,reg_ic_password,vec_ic_password,vec_ic_password_asterisks",
        "paste=abc_ic_menu_paste_mtrl_am_alpha,ic_content_paste",
        "pause=ic_pause,ic_pause_gray,ic_pause_gray_2,ic_pause_large,ic_pause_small,ic_pause_white_large," +
        "ic_video_pause,ic_video_pause_conv,music_message_pause_icon,vec_ic_music_pause,wa_ic_pause_filled",
        "pause_circle=ic_sticker_sound_pause,vec_ic_pause_circle,wa_ic_pause_circle_filled",
        "payments=ic_paid,ic_paid_fill,vec_ic_upr_payments_generic,wa_ic_paid",
        "pencil_ai=ic_hi_tab_write_anything,ic_pencil_ai,sticker_maker_create_with_ai,wds_ic_pencil_ai,wds_pencil_ai," +
        "wds_pencil_ai_filled",
        "person=avatar_contact_colorable,avatar_person_colorable,avatar_person_colorable_alpha8," +
        "avatar_person_colorable_large,ic_attachment_contact,ic_person,ic_person_filled,ic_person_small," +
        "vec_ic_person_white,vec_phone_number_preview_placeholder_person,wa_ic_person",
        "person_add=ic_action_add_person_shadow,ic_person_add,ic_person_add_2,ic_person_add_3,ic_person_add_filled," +
        "ic_person_add_large,ic_person_add_white,ic_person_add_white_filled,vec_ic_person_add_outline",
        "person_cancel=ic_person_cancel",
        "person_check=wa_ic_how_to_reg,wa_ic_person_check",
        "person_circle=ic_account_circle,ic_account_circle_white,vec_ic_account_circle,wa_ic_account_circle," +
        "wds_3p_account_circle",
        "person_circle_add=ic_account_circle_add",
        "person_circle_add|person_add=vec_ic_person_add_white,wds_ic_group_add",
        "person_circle_off=ic_account_circle_off,wa_ic_account_circle_off",
        "person_off=ic_person_off",
        "person_pending=vec_ic_pending_participants,wds_ic_person_pending",
        "person_remove=vec_ic_action_remove_person_filled,vec_ic_person_remove",
        "person_reply=wa_ic_person_reply",
        "person_search=vec_sticker_info_view_more_creator",
        "person_settings=ic_manage_accounts,wds_ic_person_gear",
        "person_shield=vec_ic_person_shield",
        "person_transfer=ic_chat_assignement,ic_chat_assignment_grey,ic_person_transfer_arrow,ic_vec_chat_assignment," +
        "vec_ic_contact_manager_transfer_person,vec_ic_person_transfer_arrow",
        "person_warning=ic_settings_linkedaccount",
        "phone_blocked=ic_upi_number_deactivate",
        "phone_check=vec_ic_security_update_good",
        "phone_message=ic_perm_phone_msg",
        "phone_shake=vec_edgesensor_high",
        "phone_waves=ic_upi_number_activate",
        "photo_add=vec_add_photo_alternate",
        "photo_library=gallery_ic_photo_library,ic_filter,vec_ic_photo_library,wa_ic_filter,wa_ic_filter_filled",
        "picture_in_picture=ic_pip_indication,wa_ic_picture_in_picture_alt",
        "pin=ic_push_pin,vec_message_badge_pinned,vec_message_badge_pinned_anim,wa_ic_push_pin",
        "pin_list=vec_ic_pinboard_open",
        "pin_meta_one=vec_ic_pin_meta_one_badge",
        "pin_off=ic_action_unpin,ic_action_unpin_in_chat,vec_ic_action_unpin_in_chat,vec_ic_push_pin_slash",
        "pin_on=ic_push_pin_filled,wa_ic_push_pin_filled",
        "pin_star=ic_aura_pin",
        "pip_exit=ptv_ic_show_in_chat",
        "pizza=ic_local_pizza",
        "play=ic_play_arrow,ic_play_arrow_filled,ic_play_arrow_gray,ic_play_arrow_gray_2,ic_play_arrow_large," +
        "ic_play_arrow_small,ic_play_arrow_small_2,ic_video_play,ic_video_play_conv,ig_reel_player_play," +
        "instant_chat_list_unread_play_filled,music_message_play_icon,ptt_recording_ic_play,vec_ic_music_play," +
        "vec_ic_play_arrow_filled",
        "play_circle=ic_sticker_sound_play,ic_video_play_button",
        "play_circle_sparkle=ic_ai_tab_animate_photo,ic_null_state_animate_photo,wds_ic_ai_animate_filled," +
        "wds_ic_meta_ai_play_animate",
        "podcast=ic_podcasts",
        "poll=ic_attachment_poll_v2,msg_status_poll_v2",
        "power=vec_ic_power,vec_pixel_besties_toggle_off",
        "power_on=vec_pixel_besties_toggle_on",
        "premium=ic_subscriptions,vec_ic_get_more_storage,vec_ic_premium_aura,vec_ic_premium_aura_action," +
        "vec_ic_premium_aura_outline,vec_ic_wa_plus,vec_sticker_premium_loading_mark",
        "premium_check=vec_ic_premium_aura_check_toolbar",
        "presets=wa_ic_presets",
        "price_tag=ic_gift_card,ic_offer_tag,ic_sell,ic_tag",
        "progress_ring=circular",
        "qr=ic_pmta_qr_code,ic_qr_code,vec_ic_qr_code,vec_ic_upi_qr_code",
        "qr_scan=ic_qr_scan_chat_list",
        "quality_max=ic_quality_max_off",
        "quality_max_failed=ic_quality_max_failed",
        "quality_max_on=ic_quality_max_filled",
        "quality_original=ic_media_quality_original",
        "quality_sd=ic_quality_sd_off",
        "question_mark=ic_question_mark",
        "quick_actions=vec_ic_overview_key",
        "quote=ic_format_quote",
        "reaction_add=ic_add_reaction",
        "real=currency_br_real_mono,ic_payments_currency_symbol",
        "real_estate=ic_real_estate_agent",
        "receipt=ic_receipt,ic_reciept,ic_tools_orders,ic_txn_empty,vec_ic_receipt_filled,wa_ic_receipt," +
        "wa_ic_receipt_alpha8",
        "receipt_delivered=message_got_read_receipt_from_target_onmedia,message_got_receipt_from_target," +
        "message_got_receipt_from_target_alpha8,message_got_receipt_from_target_onmedia",
        "receipt_pending=message_unsent,message_unsent_onmedia",
        "receipt_sent=message_got_receipt_from_server,message_got_receipt_from_server_alpha8," +
        "message_got_receipt_from_server_onmedia,msg_status_server_receive",
        "receive_from_mobile=wds_ic_receive_from_mobile",
        "recurring_payment=ic_subscriptions_meta_one_4b,vec_ic_hatch_subscriptions",
        "reels=ic_attachment_reels,ic_reels,meta_saves_ic_facebook_reels_filled_24,wds_ic_reels_filled",
        "refresh=cl18_ic_action_reload,ic_refresh,ic_refresh_white,ic_regenerate_with_paddings," +
        "ic_transcription_retry_icon,ic_update_pack,imagine_regenerate_white,vec_ic_refresh_v2,wa_ic_refresh",
        "remove_circle=ic_do_not_disturb_on,side_chat_clear_icon,vec_ic_do_not_disturb_on," +
        "vec_ic_do_not_disturb_on_filled,vec_ic_remove_circle_outline,wa_ic_remove_circle",
        "rename=ic_rename",
        "repeat=baseline_repeat_24,vec_ic_repeat",
        "repeat_on=wds_ic_reshare_check",
        "replay=ic_replay,ic_video_restart,instant_chat_replay_icon,vec_ic_replay",
        "reply=ic_reply,vec_ic_reply",
        "report_message=ic_message_report,spam_header_icon,vec_ic_report_to_admin",
        "reset=vec_ic_undo_wds",
        "restaurant=ic_restaurant,wa_ic_restaurant",
        "rewind_10s=rewind_10",
        "robot=vec_ic_ai_agents",
        "rotate_left=ic_rotate_90_degrees_ccw",
        "rupee=ic_currency_rupee,wds_ic_currency_india_rupee,wds_ic_currency_rupee,wds_ic_currency_rupee_filled",
        "schedule_send=ic_marketing_message_small_scheduled_icon,wa_ic_schedule_send,wa_ic_schedule_send_filled",
        "school=ic_ai_tab_learn_something,ic_biz_ai_coaching,ic_school,wds_ic_school_filled",
        "screen_share=vec_ic_mobile_screen_share",
        "search=abc_ic_search_api_material,ic_search,ic_search_small,ic_search_white,ic_search_white_alpha8," +
        "meta_brand_design_system_icons_raster_circle_handle_outline_16,vec_ic_search",
        "search_off=ic_search_off",
        "search_sparkle=psi_search_ic_search_sparkle",
        "select_all=abc_ic_menu_selectall_mtrl_alpha,ic_playlist_add_check",
        "send=ic_ig_direct_pano,ic_mango_suggested_reply_send,ic_marketing_message_small_sent_icon,ic_send," +
        "ic_send_icon_outline,ic_send_outline,ic_send_sms_to_wa,input_send,input_send_alpha8," +
        "meta_brand_design_system_icons_raster_paper_airplane_outline_24,vec_sticker_info_send,wa_ic_send",
        "send_ai=ic_ai_send_filled,ic_ai_tab_send_filled,wds_ic_send_ai",
        "send_to_mobile=ic_send_to_mobile,vec_ic_send_to_mobile",
        "settings_gear=ic_ios_settings,ic_model_storage,ic_settings,ic_settings_alpha8," +
        "meta_brand_design_system_icons_raster_gear_outline_24,vec_ic_setting_list,wa_archive_overflow_ic_settings," +
        "wa_ic_settings,wa_ic_settings_filled",
        "shape_circle=ic_sticker_shape_circle",
        "shape_heart=ic_sticker_shape_heart",
        "shape_square=ic_sticker_shape_square",
        "shape_star=ic_sticker_shape_star",
        "shapes=ic_interests,vec_account_other_apps",
        "share=abc_ic_menu_share_mtrl_alpha,ic_share,ic_share_filled,ic_share_small,vec_ic_share",
        "shield=ic_shield,vec_ic_shield",
        "shield_alert=ic_gpp_maybe,ic_safety_tip,wds_vec_ic_safety_tip",
        "shield_check=ic_hatch_approval_history,ic_trust_signal,ic_verified_user,ic_verified_user_small," +
        "vec_ic_upi_verified_badge,vec_ic_verified_user,vec_ic_verified_user_filled,verified_user_shield",
        "shield_info=vec_ic_privacy_tip",
        "shield_lock=ic_shield_lock,passkey_payment_icon,vec_ic_shield_lock",
        "shield_person=vec_ic_shield_person",
        "shield_security=ic_security,vec_ic_security",
        "shopping_bag=ic_action_view_shop,ic_hi_tab_shopping,ic_shopping_bag,ic_shopping_bag_filled," +
        "ic_shopping_bag_small,vec_ic_shopping_bag_outline",
        "shopping_cart=ic_hatch_shopify_cart,ic_shopping_cart,ic_shopping_cart_filled,ic_shopping_cart_small," +
        "ic_shopping_cart_white,vec_ic_shopping_cart",
        "side_panel=hatch_ic_side_navigation",
        "sim_card=caravan_ic_account_entry,ic_sim_card",
        "slash_command=ic_dash_toggle",
        "smartphone=backup_info_card_menu_phone,ic_mobile_recharge,ic_phone_android,ic_phone_camera,ic_phone_iphone," +
        "ic_pmta_mobile,vec_ic_phone,vec_ic_phone_android,vec_ic_upr_mobile_money_fallback," +
        "vec_ic_upr_mobile_money_placeholder,vec_ic_upr_mobile_pay",
        "smiley_bubble=wds_ic_greetings_face",
        "sms=wds_ic_message_waiting",
        "sort=ic_action_sort",
        "spa=ic_spa",
        "sparkles=ic_expressive_bg_entry_point,ic_stars,stars_v2",
        "speaker_view=ic_grid_speaker",
        "sports_soccer=ic_sports_soccer",
        "square_dashed=wds_ic_square_dashed",
        "star=ic_google_reviews_star,ic_media_unstarred,ic_star,ic_star_alpha8,ic_star_large,ic_star_white," +
        "message_rating_star,message_star_teal_anim,pix_ic_set_default,vec_ic_music_star_outlined," +
        "vec_ic_music_star_rate_outlined,vec_ic_star,vec_ic_star_outlined,vec_sticker_info_star",
        "star_off=ic_action_unstar,vec_sticker_info_remove_from_favs",
        "star_on=ic_media_starred,message_star,message_star_media_gallery,vec_ic_music_star_filled," +
        "vec_ic_music_star_rate_filled,vec_ic_star_filled,vec_pix_default_star",
        "status_add=ic_add_to_status,ic_new_status_tip",
        "status_ring=ic_content_status,ic_status,insights_status_icon,vec_ic_status,vec_ic_status_placeholder",
        "sticker_add=expressions_tray_v4_create,vec_create_sticker_media_view,vec_create_sticker_plus," +
        "wds_ic_sticker_plus_add",
        "sticker_outline=ic_sticker_outline_off",
        "sticker_outline_on=ic_sticker_outline",
        "sticker_pack=ic_sticker_pack,ic_sticker_pack_outlined,mark_sticker_pack",
        "sticker_pack_add=vec_add_sticker_pack,vec_sticker_info_add_sticker_pack",
        "sticker_reaction_love=sticker_reaction_love_focus",
        "sticker_reaction_sad=sticker_reaction_sad_focus",
        "sticker_reaction_wow=sticker_reaction_wow_focus",
        "sticker_reply=wds_ic_sticker_arrow_reply",
        "sticker_search=wa_wds_ic_stickerpack_search_magnifying_glass_search_badge",
        "sticker_suggestion=sticker_contextual_suggestion,sticker_rec",
        "sticky_note=ic_contact_notes,vec_ic_filter_chat,wds_ic_sticky_note_2",
        "stop=hatch_browser_stop,ic_stop_filled,live_dictation_stop,sticker_sound_stop,vec_ic_stop," +
        "vec_meta_ai_composer_stop",
        "stop_circle=ic_stop_circle,vec_ic_stop_generation_bubble",
        "store=ic_attachment_catalog,ic_quick_action_catalog,ic_store,ic_store_filled,ic_store_large,ic_store_small," +
        "ic_store_white,ic_store_white_filled,ic_storefront,image_profile_biz_photo_empty,insights_profile_icon," +
        "meta_ai_storefront,payment_merchant_avatar_glyph,vec_ic_store,wamo_biz_profile_picture_placeholder_small",
        "store_search=ic_find_businesses,ic_find_businesses_alpha8",
        "suggested_groups=vec_ic_member_suggested_groups_inner",
        "summarize_ai=ic_summarize_ai,icn_summarization_android",
        "swap_horizontal=ic_sync_alt,profile_account_swap_horiz,vec_ic_sync_alt",
        "symbols=ic_emoji_symbols",
        "sync=ic_sync,ic_sync_gray,ic_sync_white,rotating_arrow,vec_ic_sync",
        "table=bot_rich_response_table_icon",
        "template_cards=status_template_attribution_icon",
        "template_tool=ic_template_tool",
        "text_aa=ic_match_case,ic_text_sticker_action,vec_ic_match_case",
        "text_align_center=ic_format_align_center,meta_brand_design_system_icons_raster_three_lines_centered_filled_16," +
        "meta_brand_design_system_icons_raster_three_lines_centered_filled_24," +
        "meta_brand_design_system_icons_raster_three_lines_centered_outline_16," +
        "meta_brand_design_system_icons_raster_three_lines_centered_outline_24",
        "text_align_left=ic_format_align_left",
        "text_align_right=ic_format_align_right",
        "text_background=text_change_bg_non_active",
        "text_background_on=text_change_bg",
        "text_search=vec_ic_text_search",
        "text_tool=ic_title,vec_ic_text_tool",
        "third_party_chat=wds_ic_third_party_chat,wds_ic_third_party_chat_filled",
        "third_party_chat_on=wds_ic_third_party_chat_unread",
        "thumb_down=ic_thumb_down,ic_thumb_down_alpha8,vec_ic_thumb_down",
        "thumb_up=expressions_tray_v4_mood_thumbs_up,ic_ads_like,ic_thumb_up,vec_ic_thumb_up",
        "thumbs_up_down=vec_ic_thumbs_up_down,vec_ic_thumbs_up_down_white",
        "timeline_completed=ic_timeline_completed",
        "timeline_open=ic_timeline_open",
        "timeline_progress=ic_timeline_progress",
        "toggle=vec_ic_toggle_off",
        "toolbox=ic_home_repair_service",
        "touch_gesture=hatch_browser_pan,ic_touch_app",
        "tractor=ic_agriculture",
        "transfer_ownership=vec_ic_transfer_ownership",
        "trash_bin_body=rec_bucket_body",
        "trash_bin_lid=rec_bucket_lid",
        "trending_up=vec_ic_catalog_recommendation_trending_up,vec_ic_trending_up",
        "triangle_right=ic_chat_icon_change_arrow",
        "trophy=quiz_icon,quiz_trophy",
        "tune=ic_manage_prefs,ic_tune,vec_ic_tune,vec_ic_tune_large",
        "unarchive=ic_unarchive",
        "unbundle_groups=vec_ic_unbundle_groups_btn",
        "undo=ic_cam_undo_new,ic_undo,ic_undo_white,instant_camera_undo_arrow",
        "upload=ic_upload,ic_upload_large,ic_upload_small,ic_upload_white,ic_upload_white_small,ic_viewonce_retry",
        "verified_badge=ic_business_banner_verified,ig_reel_player_verified,outline_verified,wds_ic_verified",
        "verified_badge_add=ic_verified_badge_add",
        "verified_badge_remove=ic_verified_badge_remove",
        "video_call_add=vec_ic_video_call",
        "video_library=vec_ic_imagine_animate_m1",
        "video_off=ic_videocam_off,ic_videocam_off_filled",
        "videocall=frame_overlay_gallery_video,ic_action_video_call,ic_action_video_call_filled,ic_btn_call_video," +
        "ic_motion_photo_video,ic_videocam,ic_videocam_filled_large,ic_videocam_filled_small,ic_videocam_large," +
        "ic_videocam_small,ic_videocam_white,ic_videocam_white_alpha8,ic_videocam_white_filled,mark_video," +
        "vec_ic_videocam_white,video",
        "videocall_dropdown=ic_unified_video_icon,vec_ic_unified_video_icon,vec_ic_videocam_with_chevron",
        "videocall_incoming=call_log_bubble_video_call_incoming_filled_wds",
        "videocall_missed=ic_missed_video_call,ic_missed_video_call_alt,missed_video_call_24",
        "videocall_outgoing=call_log_bubble_video_call_outgoing_filled_wds",
        "view_once=ic_viewonce,msg_status_ephemeral_ring,vec_ic_view_once_black_toggle_ptt," +
        "vec_ic_view_once_gray_toggle_media,vec_ic_view_once_gray_toggle_ptt",
        "view_once_digit=msg_status_viewonce_one",
        "view_once_on=vec_ic_android_view_once_black_selected,vec_ic_android_view_once_selected," +
        "vec_ic_android_view_once_selected_white",
        "view_once_one=ic_viewonce_one",
        "view_once_ring=ic_ephemeral_ring",
        "voice_chat=call_log_bubble_voice_chat,vec_ic_voice_chat_channels,wds_ic_voice_chat_channels_fill",
        "voice_chat_dropdown=vec_ic_vc_dropdown",
        "voicemail=vec_ic_voicemail",
        "volume_off=ic_volume_off,vec_ic_unmute_wds,vec_ic_volume_no_audio,vec_ic_volume_no_audio_no_padding," +
        "wa_ic_volume_off",
        "volume_up=ic_motion_photo_audio,ic_volume_up,ic_volume_up_filled,vec_ic_mute_wds,vec_ic_volume_up," +
        "wa_ic_volume_up",
        "wallet=ic_account_balance_wallet,ic_wallet_outline,vec_ic_hatch_wallet,vec_ic_upr_wallet," +
        "vec_ic_upr_wallet_fallback,vec_ic_upr_wallet_placeholder,wa_ic_wallet",
        "wallpaper=ic_wallpaper,ic_wallpaper_alpha8",
        "warning=biz_tab_notification_icon_warning,ic_warning,ic_warning_large,ic_warning_large_2,ic_warning_white," +
        "ic_warning_yellow_2,vec_ic_media_size_warning,vec_ic_warning,vec_ic_warning_filled,vec_ic_warning_large," +
        "vec_ic_warning_triangle_badge",
        "watch=vec_ic_watch",
        "waving_hand=expressions_tray_v4_mood_hi,vec_ic_waving_hand",
        "wifi=vec_wifi",
        "workspaces=ic_workspaces",
        "wrong_location=ic_wrong_location",
    )

    /** Names whose resource has a right-to-left variant of its own, so WhatsApp's glyph is already mirrored there. */
    private val RTL_VARIANTS: Array<String> = arrayOf("vec_ic_videocam_with_chevron")

    /** A checksum of the names in table order, so ids kept for one table are never read for another. */
    const val SIGNATURE: Int = 1153499414

    /** The key chains, as the rows wrote them: `emoji_sticker|emoji`. */
    val chains: Array<String>

    /** Every covered drawable name. */
    val names: Array<String>

    /** For each name, the index of its row in [chains]. */
    val keyIndex: IntArray

    /** The indexes in [names] of the names that have a right-to-left variant of their own. */
    val rtlAt: IntArray

    init {
        val c = ArrayList<String>(ROWS.size)
        val n = ArrayList<String>(ROWS.size * 4)
        val ix = ArrayList<Int>(ROWS.size * 4)
        for (row in ROWS) {
            val eq = row.indexOf('=')
            c.add(row.substring(0, eq))
            for (name in row.substring(eq + 1).split(',')) {
                n.add(name)
                ix.add(c.size - 1)
            }
        }
        chains = c.toTypedArray()
        names = n.toTypedArray()
        keyIndex = ix.toIntArray()
        val rtl = RTL_VARIANTS.toHashSet()
        rtlAt = n.indices.filter { n[it] in rtl }.toIntArray()
    }

    /** The keys of a chain, in the order a pack is asked for them. */
    fun keysOf(chain: String): List<String> = chain.split('|')

    /** A table value is a row of [chains] in its low 24 bits, and this bit says the name has a right-to-left variant of its own. */
    const val RTL_BIT = 1 shl 24

    private const val ROW_MASK = RTL_BIT - 1

    /** One value per name, in the order of [names], for the id table. */
    fun values(): IntArray {
        val v = keyIndex.copyOf()
        for (i in rtlAt) v[i] = v[i] or RTL_BIT
        return v
    }

    /** The row of [chains] a table value stands for. */
    fun rowOf(value: Int): Int = value and ROW_MASK

    /** Whether a table value is for a name with a right-to-left variant of its own. */
    fun hasRtlVariant(value: Int): Boolean = (value and RTL_BIT) != 0
}
