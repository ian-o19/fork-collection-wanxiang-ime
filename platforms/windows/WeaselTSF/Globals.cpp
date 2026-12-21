#include "stdafx.h"
#include "Globals.h"

HINSTANCE g_hInst;

LONG g_cRefDll = -1;

CRITICAL_SECTION g_cs;

// {CB0B825B-73F3-5BA8-8BDD-16542F398D0D}
static const GUID c_clsidTextService = WANXIANG_CLSID_TEXT_SERVICE;

// {CDBC08D6-F015-5BD5-8D83-641E58F01D3D}
static const GUID c_guidProfile = WANXIANG_GUID_PROFILE;

// {8E9F39CF-2D46-5E9A-99CC-CEF11DE9CE7A}
static const GUID c_guidLangBarItemButton = {
    0x8e9f39cf, 0x2d46, 0x5e9a,
    {0x99, 0xcc, 0xce, 0xf1, 0x1d, 0xe9, 0xce, 0x7a}};

// {66F5F3EF-4FB2-5CEB-AC9C-5C10D38AD2C5}
static const GUID c_guidDisplayAttributeInput = {
    0x66f5f3ef, 0x4fb2, 0x5ceb,
    {0xac, 0x9c, 0x5c, 0x10, 0xd3, 0x8a, 0xd2, 0xc5}};

#ifdef WEASEL_USING_OLDER_TSF_SDK

/* For Windows 8 */
const GUID GUID_TFCAT_TIPCAP_IMMERSIVESUPPORT = {
    0x13A016DF,
    0x560B,
    0x46CD,
    {0x94, 0x7A, 0x4C, 0x3A, 0xF1, 0xE0, 0xE3, 0x5D}};

const GUID GUID_TFCAT_TIPCAP_SYSTRAYSUPPORT = {
    0x25504FB4,
    0x7BAB,
    0x4BC1,
    {0x9C, 0x69, 0xCF, 0x81, 0x89, 0x0F, 0x0E, 0xF5}};

#endif

const GUID GUID_LBI_INPUTMODE = {
    0x2C77A81E,
    0x41CC,
    0x4178,
    {0xA3, 0xA7, 0x5F, 0x8A, 0x98, 0x75, 0x68, 0xE6}};

// {AD377151-4187-540D-82ED-51B4D28DB379}
const GUID GUID_IME_MODE_PRESERVED_KEY = {
    0xad377151, 0x4187, 0x540d,
    {0x82, 0xed, 0x51, 0xb4, 0xd2, 0x8d, 0xb3, 0x79}};
