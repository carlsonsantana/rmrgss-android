/*
 * FreeType modules registered in our build (ADR 0033), replacing the submodule's
 * include/freetype/config/ftmodule.h, which registers all of them. Selected with
 * -DFT_CONFIG_MODULES_H=<ftmodule.h> in freetype.mk. mkxp-z opens only .ttf/.otf fonts:
 * TrueType and CFF outlines (sfnt container), smooth (anti-aliased) and raster (Font#solid
 * -> TTF_RenderUTF8_Solid -> FT_RENDER_MODE_MONO) renderers, auto-hinter.
 */

FT_USE_MODULE( FT_Module_Class, autofit_module_class )
FT_USE_MODULE( FT_Driver_ClassRec, tt_driver_class )
FT_USE_MODULE( FT_Driver_ClassRec, cff_driver_class )
FT_USE_MODULE( FT_Module_Class, psaux_module_class )
FT_USE_MODULE( FT_Module_Class, psnames_module_class )
FT_USE_MODULE( FT_Module_Class, pshinter_module_class )
FT_USE_MODULE( FT_Module_Class, sfnt_module_class )
FT_USE_MODULE( FT_Renderer_Class, ft_smooth_renderer_class )
FT_USE_MODULE( FT_Renderer_Class, ft_raster1_renderer_class )

/* EOF */
